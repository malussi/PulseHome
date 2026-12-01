package com.example.pulsehome.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// Cuenta las escrituras que quedaron guardadas en el celular esperando conexión.
// Firebase las conserva en su caché local y las envía solas cuando vuelve internet.
// Cada escritura que se hace sin conexión suma una; cuando el servidor la confirma, resta una.
object EscriturasPendientes {
    private val _cantidad = MutableStateFlow(0)
    val cantidad: StateFlow<Int> = _cantidad

    fun sumar() {
        _cantidad.value = _cantidad.value + 1
    }

    // Nunca baja de cero, aunque llegue una confirmación de más.
    fun restar() {
        _cantidad.value = (_cantidad.value - 1).coerceAtLeast(0)
    }
}
