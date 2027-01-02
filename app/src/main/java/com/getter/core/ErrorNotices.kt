package com.getter.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Android cuts pop-up messages off after two lines, so longer ones get a window. */
object ErrorNotices {
    /** About two lines on a narrow phone. */
    private const val LONGEST_TOAST = 70

    private val _opened = MutableStateFlow<String?>(null)
    val opened: StateFlow<String?> = _opened.asStateFlow()

    /** [message] is already translated. */
    fun show(context: Context, message: String) {
        if (message.length > LONGEST_TOAST) {
            _opened.value = message
            return
        }
        Handler(Looper.getMainLooper()).post { Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show() }
    }

    fun close() {
        _opened.value = null
    }
}
