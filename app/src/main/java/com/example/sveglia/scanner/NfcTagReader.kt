package com.example.sveglia.scanner

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sveglia.data.model.DismissCode

enum class NfcStatus { UNSUPPORTED, DISABLED, ENABLED }

fun Context.isNfcSupported(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)

fun Context.nfcStatus(): NfcStatus {
    val adapter = if (isNfcSupported()) NfcAdapter.getDefaultAdapter(this) else null
    return when {
        adapter == null -> NfcStatus.UNSUPPORTED
        adapter.isEnabled -> NfcStatus.ENABLED
        else -> NfcStatus.DISABLED
    }
}

/** Opens the system screen where the user can turn NFC on. */
fun Context.openNfcSettings() {
    try {
        startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
    } catch (e: Exception) {
        startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }
}

/** Current NFC status, updated when the user turns NFC on or off. */
@Composable
fun rememberNfcStatus(): NfcStatus {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(context.nfcStatus()) }

    DisposableEffect(context, lifecycleOwner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                status = context.nfcStatus()
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
            Context.RECEIVER_NOT_EXPORTED
        )
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) status = context.nfcStatus()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    return status
}

/**
 * While [enabled] and the activity is resumed, puts NFC in reader mode and reports every tag
 * that is tapped as a [DismissCode] (its hardware id) on the main thread. Reader mode also stops
 * other apps from reacting to the tag meanwhile.
 */
@Composable
fun NfcTagReaderEffect(
    enabled: Boolean,
    onTagRead: (DismissCode) -> Unit
) {
    val activity = LocalContext.current.findActivity()
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnTagRead by rememberUpdatedState(onTagRead)

    DisposableEffect(activity, lifecycleOwner, enabled) {
        val adapter = activity?.let { NfcAdapter.getDefaultAdapter(it) }
        if (!enabled || activity == null || adapter == null) {
            return@DisposableEffect onDispose {}
        }

        val mainHandler = Handler(Looper.getMainLooper())
        val callback = NfcAdapter.ReaderCallback { tag ->
            val code = DismissCode.nfcTag(tag.id) ?: return@ReaderCallback
            mainHandler.post { currentOnTagRead(code) }
        }
        var isReaderOn = false

        fun startReader() {
            if (isReaderOn) return
            try {
                adapter.enableReaderMode(activity, callback, READER_FLAGS, null)
                isReaderOn = true
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start NFC reader mode", e)
            }
        }

        fun stopReader() {
            if (!isReaderOn) return
            isReaderOn = false
            try {
                adapter.disableReaderMode(activity)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to stop NFC reader mode", e)
            }
        }

        // Reader mode is allowed only while the activity is in the foreground.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> startReader()
                Lifecycle.Event.ON_PAUSE -> stopReader()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mainHandler.removeCallbacksAndMessages(null)
            stopReader()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val READER_FLAGS =
    NfcAdapter.FLAG_READER_NFC_A or
        NfcAdapter.FLAG_READER_NFC_B or
        NfcAdapter.FLAG_READER_NFC_F or
        NfcAdapter.FLAG_READER_NFC_V or
        NfcAdapter.FLAG_READER_NFC_BARCODE or
        NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

private const val TAG = "NfcTagReader"
