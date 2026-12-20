package com.streamdesk

import android.app.Application

class App : Application() {
    val link: PcLink by lazy { PcLink(this) }
}
