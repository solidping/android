package io.solidping.app

/**
 * What the dashboard says about its menu, which carries the entry of this app's settings
 * (solidping: web/dash0/src/lib/native-app.ts).
 */
enum class MenuMessage(private val text: String) {
    SHOWN("menu-shown"),
    HIDDEN("menu-hidden"),
    OPEN_SETTINGS("open-settings"),
    ;

    companion object {
        /** The object the page sends its messages to: `window.solidpingApp.postMessage(message)`. */
        const val JS_OBJECT = "solidpingApp"

        /** Null for a message of a newer server. */
        fun parse(text: String?): MenuMessage? = entries.find { it.text == text }
    }
}
