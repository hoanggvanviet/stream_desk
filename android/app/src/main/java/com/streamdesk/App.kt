package com.streamdesk

import android.app.Application

class App : Application() {
    val link: PcLink by lazy { PcLink(this) }
    val voice: VoiceAssistant by lazy { VoiceAssistant(this, link) }
}
