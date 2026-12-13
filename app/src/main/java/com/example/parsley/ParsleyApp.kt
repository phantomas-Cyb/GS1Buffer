package com.example.parsley

import android.app.Application
import com.example.parsley.di.AppContainer

class ParsleyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
