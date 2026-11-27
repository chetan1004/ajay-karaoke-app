package com.example

import android.app.Application
import com.example.audio.AudioDecoderAndSeparator
import com.example.audio.AudioRouteMonitor
import com.example.audio.Mp4ExportEngine
import com.example.data.local.KaraokeDatabase
import com.example.data.remote.LrcLibClient
import com.example.data.repository.KaraokeRepository

class KaraokeApp : Application() {

    lateinit var database: KaraokeDatabase
        private set

    lateinit var repository: KaraokeRepository
        private set

    lateinit var lrcLibClient: LrcLibClient
        private set

    lateinit var separator: AudioDecoderAndSeparator
        private set

    lateinit var routeMonitor: AudioRouteMonitor
        private set

    lateinit var exportEngine: Mp4ExportEngine
        private set

    override fun onCreate() {
        super.onCreate()
        database = KaraokeDatabase.getInstance(this)
        repository = KaraokeRepository(this, database.karaokeDao())
        lrcLibClient = LrcLibClient()
        separator = AudioDecoderAndSeparator(this)
        routeMonitor = AudioRouteMonitor(this)
        exportEngine = Mp4ExportEngine(this)
    }
}
