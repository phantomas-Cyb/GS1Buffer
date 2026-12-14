package com.example.parsley.datawedge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.parsley.ParsleyApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DataWedgeScanReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()

        val raw = intent.getStringExtra(EXTRA_DATA_STRING)
        val label = intent.getStringExtra(EXTRA_LABEL_TYPE)

        Log.d(
            TAG,
            "onReceive action=${intent.action} raw=${raw?.take(80)} label=$label extras=${intent.extras?.keySet()}"
        )

        if (raw.isNullOrEmpty()) {
            Log.w(TAG, "Missing extra: $EXTRA_DATA_STRING")
            pending.finish()
            return
        }

        val app = context.applicationContext as ParsleyApp
        val ingestor = app.container.ingestor

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val stored = ingestor.ingest(raw, label)
                Log.d(TAG, if (stored) "Ingest OK" else "Duplicate skipped")
            } catch (t: Throwable) {
                Log.e(TAG, "Ingest FAILED", t)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "DataWedgeScanReceiver"
        const val EXTRA_DATA_STRING = "com.symbol.datawedge.data_string"
        const val EXTRA_LABEL_TYPE = "com.symbol.datawedge.label_type"
    }
}
