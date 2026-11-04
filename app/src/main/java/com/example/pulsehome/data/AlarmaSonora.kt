package com.example.pulsehome.data

import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Alarma sonora del nodo simulado: mientras el flujo entregue true suena un pitido cada segundo
// por el canal de alarmas, y se detiene cuando el monitor la silencia. No necesita permisos.
object AlarmaSonora {

    fun iniciar(scope: CoroutineScope, activa: Flow<Boolean>) {
        scope.launch {
            activa.distinctUntilChanged().collectLatest { suena ->
                if (!suena) return@collectLatest
                // Si el dispositivo no puede crear el generador de tonos, la alarma queda solo visual.
                val tono = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 80) }.getOrNull()
                    ?: return@collectLatest
                try {
                    while (isActive) {
                        tono.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500)
                        delay(1_000)
                    }
                } finally {
                    tono.release()
                }
            }
        }
    }
}
