package com.bytelog.app.assistant.ondevice

import android.content.Context

/** The open source build has no Google Play services, so no Gemini Nano: downloaded models only. */
object OnDeviceFlavor {
    fun nano(context: Context): NanoSupport? = null
}
