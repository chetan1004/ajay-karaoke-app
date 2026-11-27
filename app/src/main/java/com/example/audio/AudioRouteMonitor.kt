package com.example.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OutputRouteCategory {
    WIRED_HEADPHONES,
    USB_AUDIO,
    BLUETOOTH,
    BUILTIN_SPEAKER
}

data class AudioInputOption(
    val id: Int,
    val label: String,
    val typeLabel: String,
    val isExternal: Boolean,
    val deviceInfo: AudioDeviceInfo
)

data class AudioRouteState(
    val outputCategory: OutputRouteCategory = OutputRouteCategory.BUILTIN_SPEAKER,
    val outputLabel: String = "Phone Speaker (No Headphones)",
    val headphonesConnected: Boolean = false,
    val isBluetoothOutput: Boolean = false,
    val availableInputs: List<AudioInputOption> = emptyList(),
    val selectedInputId: Int? = null,
    val estimatedRouteLatencyMs: Int = 40
) {
    val selectedInput: AudioInputOption?
        get() = availableInputs.firstOrNull { it.id == selectedInputId }
            ?: availableInputs.firstOrNull { it.isExternal }
            ?: availableInputs.firstOrNull()

    val routeSummary: String
        get() = "Out: $outputLabel | In: ${selectedInput?.label ?: "Default Mic"}"
}

/**
 * Monitors real Android audio output & input routes via AudioManager and AudioDeviceCallback.
 * Prioritizes wired headphones and external wired/USB microphones, and flags Bluetooth latency
 * or speaker bleed risks honestly.
 */
class AudioRouteMonitor(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _routeState = MutableStateFlow(AudioRouteState())
    val routeState: StateFlow<AudioRouteState> = _routeState.asStateFlow()

    private var registered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshRoutes()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshRoutes()
        }
    }

    fun startMonitoring() {
        if (registered) return
        registered = true
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        refreshRoutes()
    }

    fun stopMonitoring() {
        if (!registered) return
        registered = false
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
    }

    fun selectInputDevice(deviceId: Int) {
        _routeState.value = _routeState.value.copy(selectedInputId = deviceId)
    }

    fun refreshRoutes() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)

        val wiredOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        val btOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }

        val (category, outLabel, hasHeadphones, isBt, estLatency) = when {
            wiredOut != null -> Tuple5(
                OutputRouteCategory.WIRED_HEADPHONES,
                "Wired Headphones (${wiredOut.productName})",
                true,
                false,
                25
            )
            usbOut != null -> Tuple5(
                OutputRouteCategory.USB_AUDIO,
                "USB Audio (${usbOut.productName})",
                true,
                false,
                35
            )
            btOut != null -> Tuple5(
                OutputRouteCategory.BLUETOOTH,
                "Bluetooth (${btOut.productName})",
                true,
                true,
                160
            )
            else -> Tuple5(
                OutputRouteCategory.BUILTIN_SPEAKER,
                "Phone Speaker (No Headphones)",
                false,
                false,
                45
            )
        }

        val inputOptions = inputs
            .filter {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
            }
            .map { dev ->
                val (typeLabel, isExternal) = when (dev.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired External Mic" to true
                    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB External Mic" to true
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Mic (Low BW)" to true
                    else -> "Built-in Phone Mic" to false
                }
                val product = dev.productName?.toString()?.trim().orEmpty()
                val label = if (product.isNotBlank() && !isExternal) {
                    "Phone Mic"
                } else if (product.isNotBlank()) {
                    "$typeLabel ($product)"
                } else {
                    typeLabel
                }
                AudioInputOption(
                    id = dev.id,
                    label = label,
                    typeLabel = typeLabel,
                    isExternal = isExternal,
                    deviceInfo = dev
                )
            }
            .sortedByDescending { it.isExternal }

        val prevSelected = _routeState.value.selectedInputId
        val validSelection = if (inputOptions.any { it.id == prevSelected }) {
            prevSelected
        } else {
            inputOptions.firstOrNull { it.isExternal }?.id ?: inputOptions.firstOrNull()?.id
        }

        _routeState.value = AudioRouteState(
            outputCategory = category,
            outputLabel = outLabel,
            headphonesConnected = hasHeadphones,
            isBluetoothOutput = isBt,
            availableInputs = inputOptions,
            selectedInputId = validSelection,
            estimatedRouteLatencyMs = estLatency
        )
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
