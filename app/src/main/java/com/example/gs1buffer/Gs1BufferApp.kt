package com.example.gs1buffer

import android.app.Application
import com.example.gs1buffer.di.AppContainer

class Gs1BufferApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
