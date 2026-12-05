//! xAI Grok speech-to-text: `POST {base_url}/stt` (multipart).
//!
//! Not OpenAI-compatible: `api.x.ai` has no `/audio/transcriptions`. Request fields: `model`,
//! optional `keyterm` (vocabulary bias, repeated), then `file` (WAV) last. Response
//! `{"text":"..."}`. See <https://docs.grok.com/developers/model-capabilities/audio/speech-to-text>.

use std::time::Duration;

use async_trait::async_trait;
use reqwest::multipart::{Form, Part};

use super::http::{join_url, CallSite, CloudHttp};
use super::wav::encode_wav_pcm16;
use super::{script_lang, AsrContext, AsrProvider, Transcript};
use crate::audio::AudioClip;
use crate::error::{ProviderErrorKind, Stage};
use crate::secrets::ApiKey;
use crate::Result;

/// Max keyterms xAI accepts; each term is capped at [`KEYTERM_CHARS`].
const KEYTERM_MAX: usize = 100;
const KEYTERM_CHARS: usize = 50;

pub struct XaiAsr {
    http: CloudHttp,
    base_url: String,
    api_key: ApiKey,
    model: String,
    call: CallSite,
}

impl XaiAsr {
    /// `model` comes from `CloudService::asr_model` (see `route::suggested_models`).
    pub fn new(
        http: CloudHttp,
        base_url: impl Into<String>,
        api_key: ApiKey,
        model: impl Into<String>,
        timeout: Duration,
    ) -> Self {
        Self {
            http,
            base_url: base_url.into(),
            api_key,
            model: model.into(),
            call: CallSite {
                stage: Stage::Asr,
                provider: "xai".into(),
                timeout,
            },
        }
    }

    /// Overrides the name used in logs and errors (e.g. the `CloudService::id`).
    pub fn with_name(mut self, name: impl Into<String>) -> Self {
        self.call.provider = name.into();
        self
    }
}

impl std::fmt::Debug for XaiAsr {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("XaiAsr")
            .field("name", &self.call.provider)
            .field("base_url", &self.base_url)
            .field("model", &self.model)
            .field("has_key", &!self.api_key.is_empty())
            .finish()
    }
}

#[async_trait]
impl AsrProvider for XaiAsr {
    fn name(&self) -> &str {
        &self.call.provider
    }

    async fn transcribe(&self, clip: &AudioClip, ctx: &AsrContext) -> Result<Transcript> {
        // Option fields must precede `file` (xAI ignores fields sent after the file).
        let mut form = Form::new().text("model", self.model.clone());
        for term in ctx
            .vocabulary
            .iter()
            .map(|t| t.trim())
            .filter(|t| !t.is_empty())
            .take(KEYTERM_MAX)
        {
            let clipped: String = term.chars().take(KEYTERM_CHARS).collect();
            form = form.text("keyterm", clipped);
        }
        let file = Part::bytes(encode_wav_pcm16(clip))
            .file_name("audio.wav")
            .mime_str("audio/wav")
            .map_err(|_| self.call.error(ProviderErrorKind::BadResponse))?;
        form = form.part("file", file);

        let req = self
            .http
            .client()
            .post(join_url(&self.base_url, "stt"))
            .bearer_auth(self.api_key.expose())
            .multipart(form);
        let v = self.call.send_json(req).await?;
        let text = v
            .get("text")
            .and_then(|t| t.as_str())
            .ok_or_else(|| self.call.error(ProviderErrorKind::BadResponse))?
            .trim()
            .to_owned();
        let lang = script_lang(&text);
        Ok(Transcript { text, lang })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::asr::http::cloud_http_client;
    use crate::asr::test_support::*;
    use crate::{Lang, V2cError};
    use wiremock::matchers::{header, method, path};
    use wiremock::{Mock, MockServer, ResponseTemplate};

    fn asr(server: &MockServer) -> XaiAsr {
        XaiAsr::new(
            cloud_http_client().unwrap(),
            format!("{}/v1", server.uri()),
            ApiKey::new("xai-TEST"),
            "grok-voice-transcribe-2.0",
            Duration::from_millis(300),
        )
    }

    fn ctx() -> AsrContext {
        AsrContext {
            vocabulary: vec!["v2c".into(), "  ".into(), "產品名稱".into()],
            prompt: "ignored-for-xai".into(),
        }
    }

    #[tokio::test]
    async fn success_posts_stt_with_model_keyterms_and_wav_last() {
        let server = MockServer::start().await;
        Mock::given(method("POST"))
            .and(path("/v1/stt"))
            .and(header("authorization", "Bearer xai-TEST"))
            .respond_with(
                ResponseTemplate::new(200).set_body_json(serde_json::json!({"text": " 你好 v2c "})),
            )
            .expect(1)
            .mount(&server)
            .await;
        let t = asr(&server).transcribe(&tone(), &ctx()).await.unwrap();
        assert_eq!(t.text, "你好 v2c");
        assert_eq!(t.lang, Lang::Mixed);

        let req = only_request(&server).await;
        let body = String::from_utf8_lossy(&req.body);
        assert!(body.contains("name=\"model\"\r\n\r\ngrok-voice-transcribe-2.0"));
        assert!(body.contains("name=\"keyterm\"\r\n\r\nv2c"));
        assert!(body.contains("name=\"keyterm\"\r\n\r\n產品名稱"));
        assert!(!body.contains("response_format"));
        assert!(!body.contains("name=\"prompt\""));
        assert!(body.contains("filename=\"audio.wav\""));
        assert!(contains_bytes(&req.body, b"RIFF"));
        // `file` must be after option fields.
        let model_at = body.find("name=\"model\"").unwrap();
        let file_at = body.find("name=\"file\"").unwrap();
        assert!(model_at < file_at);
    }

    #[tokio::test]
    async fn status_404_is_unsupported() {
        let server = MockServer::start().await;
        Mock::given(method("POST"))
            .respond_with(ResponseTemplate::new(404).set_body_string("{}"))
            .mount(&server)
            .await;
        let err = asr(&server).transcribe(&tone(), &ctx()).await.unwrap_err();
        assert_provider_err(&err, Stage::Asr, ProviderErrorKind::Unsupported);
        assert_no_secrets(&err, &["xai-TEST", "ignored-for-xai"]);
    }

    #[tokio::test]
    async fn missing_text_is_bad_response() {
        let server = MockServer::start().await;
        Mock::given(method("POST"))
            .respond_with(ResponseTemplate::new(200).set_body_json(serde_json::json!({})))
            .mount(&server)
            .await;
        let err = asr(&server)
            .transcribe(&tone(), &AsrContext::default())
            .await
            .unwrap_err();
        assert_provider_err(&err, Stage::Asr, ProviderErrorKind::BadResponse);
    }

    #[tokio::test]
    async fn slow_response_times_out() {
        let server = MockServer::start().await;
        Mock::given(method("POST"))
            .respond_with(slow_ok(serde_json::json!({"text": "late"})))
            .mount(&server)
            .await;
        let err = asr(&server).transcribe(&tone(), &ctx()).await.unwrap_err();
        assert!(matches!(
            err,
            V2cError::Timeout {
                stage: Stage::Asr,
                ms: 300
            }
        ));
    }

    #[test]
    fn debug_hides_key() {
        let a = XaiAsr::new(
            cloud_http_client().unwrap(),
            "https://api.x.ai/v1",
            ApiKey::new("xai-SECRET"),
            "m",
            Duration::from_secs(1),
        );
        let s = format!("{a:?}");
        assert!(!s.contains("SECRET"));
        assert!(s.contains("has_key: true"));
    }
}
