package app.v2c.ime.keyboard

import android.view.inputmethod.InputConnection
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class EditorKeysTest {

    /** Records every InputConnection call as "name(args)"; returns true for boolean methods. */
    private fun recordingConnection(calls: MutableList<String>): InputConnection =
        Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
        ) { _, method, args ->
            calls += method.name + "(" + args.orEmpty().joinToString(",") + ")"
            if (method.returnType == Boolean::class.javaPrimitiveType) true else null
        } as InputConnection

    @Test
    fun spaceCommitsExactlyOneSpace() {
        val calls = mutableListOf<String>()
        val ic = recordingConnection(calls)
        EditorKeys({ ic }, { null }).space()
        assertEquals(listOf("commitText( ,1)"), calls)
    }

    @Test
    fun spaceWithoutAnEditorDoesNothing() {
        EditorKeys({ null }, { null }).space()
    }
}
