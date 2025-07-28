package org.openmw.utils

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.openmw.MyApp.Companion.app

fun Context.Toast(msg: String, isLong: Boolean = false) {
    CoroutineScope(Dispatchers.Main).launch {
        Toast.makeText(this@Toast.applicationContext, msg, if (isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
}

fun MToast(msg: String, isLong: Boolean = false) {
    CoroutineScope(Dispatchers.Main).launch {
        Toast.makeText(app, msg, if (isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
}

fun stringRes(resId: Int) = app.getString(resId)