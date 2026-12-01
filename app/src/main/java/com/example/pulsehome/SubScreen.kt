package com.example.pulsehome

import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.EstadoComando
import com.example.pulsehome.model.TipoComando
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.example.pulsehome.data.Ajustes
import com.example.pulsehome.ui.viewModel.ConexionSistema
import com.example.pulsehome.ui.viewModel.DevicesUiState

// Funciones comunes a las pantallas secundarias (las que se abren desde Perfil, Dispositivos,
// Historial, etc. y tienen una flecha para volver).

val AppCompatActivity.app: PulseHomeApp
    get() = application as PulseHomeApp

val AppCompatActivity.ajustes: Ajustes
    get() = app.ajustes

// Carga el layout, aplica los márgenes del sistema y activa la flecha de volver.
fun AppCompatActivity.setupSubScreen(layoutRes: Int) {
    setupScreen(layoutRes)
    findViewById<ImageView>(R.id.imgVolver).setOnClickListener { finish() }
}

// Escribe un mensaje de error (rojo) o de éxito (verde) en el TextView indicado.
fun AppCompatActivity.mostrarMensaje(textViewId: Int, texto: String, esError: Boolean) {
    findViewById<TextView>(textViewId).apply {
        setTextColor(
            ContextCompat.getColor(
                this@mostrarMensaje,
                if (esError) R.color.ph_alerta_texto else R.color.ph_normal_texto
            )
        )
        text = texto
    }
}

// Escribe en el encabezado el estado real de la conexión (en vez de un texto fijo).
// Si la pantalla no tiene ese texto (tvConexion), no hace nada.
fun AppCompatActivity.mostrarConexionSistema(estado: DevicesUiState) {
    val vista = findViewById<TextView?>(R.id.tvConexion) ?: return
    val (texto, color) = when (estado.conexion) {
        ConexionSistema.CONECTADO -> "Sistema conectado" to R.color.ph_normal_texto
        ConexionSistema.NODO_SIN_CONEXION -> "Dispositivo sin conexión" to R.color.ph_atencion
        ConexionSistema.SIN_CONEXION -> "Sin conexión" to R.color.ph_alerta_texto
        ConexionSistema.SIN_DISPOSITIVOS -> "Sin dispositivos" to R.color.ph_atencion
    }
    vista.text = texto
    vista.setTextColor(ContextCompat.getColor(this, color))
    if (estado.conexion == ConexionSistema.CONECTADO) app.quitarAvisoNodoSinConexion()
    mostrarDispositivoConectado(vista, estado)
    mostrarAvisoAlarma(vista, estado)
}

// Dice qué dispositivo se está mirando, para que cualquier persona sepa de dónde vienen los datos.
private fun AppCompatActivity.mostrarDispositivoConectado(conexion: TextView, estado: DevicesUiState) {
    val padre = conexion.parent as? android.widget.LinearLayout ?: return
    var linea = padre.findViewWithTag<TextView>("sensorConectado")
    if (linea == null) {
        linea = TextView(this).apply {
            tag = "sensorConectado"
            textSize = 12f
            gravity = android.view.Gravity.END
            setTextColor(ContextCompat.getColor(this@mostrarDispositivoConectado, R.color.ph_texto_secundario))
        }
        padre.addView(linea, padre.indexOfChild(conexion) + 1)
    }
    val nodo = estado.sensorNode
    linea.text = when (estado.conexion) {
        ConexionSistema.CONECTADO -> {
            val base = "${nodo?.name.orEmpty()} · ${nodo?.location.orEmpty()}"
            val lectura = nodo?.reading
            // Muestra qué tan fresco es el dato: "lectura hace 4 s".
            if (lectura == null) base
            else "$base · lectura ${com.example.pulsehome.ui.viewModel.timeAgo(lectura.measuredAtMillis, System.currentTimeMillis())}"
        }
        ConexionSistema.NODO_SIN_CONEXION -> "${nodo?.name.orEmpty()}: revisa que esté encendido"
        ConexionSistema.SIN_CONEXION -> "Revisa tu conexión a internet"
        ConexionSistema.SIN_DISPOSITIVOS -> "Agrega uno en la pestaña Dispositivos"
    }
}

// Guía corta para quien usa la app por primera vez. Se muestra sola una vez. La guía completa, con el
// significado de las luces del sensor, está en la pantalla AyudaSensorActivity (también desde Perfil).
// alCerrar corre cuando se cierra el diálogo, o de inmediato si no se muestra.
fun mostrarGuiaDeInicio(actividad: AppCompatActivity, siempre: Boolean, alCerrar: () -> Unit = {}) {
    val prefs = actividad.getSharedPreferences("pulsehome_guia", android.content.Context.MODE_PRIVATE)
    if (!siempre && prefs.getBoolean("vista", false)) {
        alCerrar()
        return
    }
    val cierre = { prefs.edit().putBoolean("vista", true).apply(); alCerrar() }
    com.google.android.material.dialog.MaterialAlertDialogBuilder(actividad)
        .setTitle("Cómo empezar")
        .setMessage(
            "1. En la pestaña Dispositivos toca \"Agregar dispositivo\" y escribe el nombre, la habitación y el ID de tu sensor.\n\n" +
                "2. Enciende el sensor. Cuando empiece a enviar datos, el dispositivo pasa a \"En línea\".\n\n" +
                "3. En Inicio elige la habitación para ver su temperatura, humedad y gas.\n\n" +
                "En Perfil, en \"Guía de uso y del sensor\", encuentras qué significan las luces y la alarma."
        )
        .setPositiveButton("Entendido") { _, _ -> cierre() }
        .setNeutralButton("Ver las luces") { _, _ ->
            cierre()
            actividad.startActivity(android.content.Intent(actividad, AyudaSensorActivity::class.java))
        }
        .setOnCancelListener { cierre() }
        .show()
}

// Debajo del texto de conexión muestra "Alarma activa" cuando la alarma del dispositivo está sonando.
// Así se ve en Inicio y en los detalles, no solo en el Panel de control. Se oculta cuando todo está normal.
// Si el dispositivo no está conectado, la última configuración guardada puede ser vieja, así que no se muestra.
private fun AppCompatActivity.mostrarAvisoAlarma(conexion: TextView, estado: DevicesUiState) {
    val padre = conexion.parent as? android.widget.LinearLayout ?: return
    var aviso = padre.findViewWithTag<TextView>("avisoActuadores")
    val nodo = estado.sensorNode
    val suena = nodo != null && nodo.connection == com.example.pulsehome.model.ConnectionStatus.CONNECTED &&
        nodo.config.alarmaActiva
    if (!suena) {
        aviso?.visibility = android.view.View.GONE
        return
    }
    if (aviso == null) {
        aviso = TextView(this).apply {
            tag = "avisoActuadores"
            gravity = android.view.Gravity.END
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@mostrarAvisoAlarma, R.color.ph_atencion))
        }
        padre.addView(aviso, padre.indexOfChild(conexion) + 1)
    }
    aviso.text = "Alarma activa"
    aviso.visibility = android.view.View.VISIBLE
}

// Agrega bajo los campos de contraseña una casilla "Mostrar contraseña". Con reglas de 8 a 64
// caracteres es fácil equivocarse al escribir a ciegas. Si el contenedor no es un LinearLayout, no hace nada.
fun AppCompatActivity.agregarMostrarContrasena(vararg campos: android.widget.EditText) {
    val tarjeta = campos.lastOrNull()?.parent as? android.view.View ?: return
    val contenedor = tarjeta.parent as? android.widget.LinearLayout ?: return
    val casilla = android.widget.CheckBox(this).apply {
        text = "Mostrar contraseña"
        textSize = 14f
        minHeight = (48 * resources.displayMetrics.density).toInt()
        setTextColor(ContextCompat.getColor(this@agregarMostrarContrasena, R.color.ph_texto_secundario))
    }
    casilla.setOnCheckedChangeListener { _, visible ->
        for (campo in campos) {
            val posicion = campo.selectionEnd
            campo.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                if (visible) android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                else android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            campo.typeface = android.graphics.Typeface.DEFAULT
            campo.setSelection(posicion.coerceIn(0, campo.text.length))
        }
    }
    contenedor.addView(casilla, contenedor.indexOfChild(tarjeta) + 1)
}

// Muestra un texto de error en el TextView indicado, o lo oculta si el texto es null.
fun AppCompatActivity.mostrarError(textViewId: Int, texto: String?) {
    findViewById<TextView>(textViewId).apply {
        text = texto.orEmpty()
        visibility = if (texto == null) android.view.View.GONE else android.view.View.VISIBLE
    }
}

// Abre Inicio y vacía la pila de pantallas: "atrás" ya no vuelve a Login o Registro.
fun AppCompatActivity.irAInicio() {
    startActivity(
        android.content.Intent(this, pantallaInicioActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
    )
}


// Botón "Silenciar alarma" de la pantalla de Inicio. Solo se ve mientras la alarma del dispositivo
// mostrado está sonando. Manda la orden por la Realtime Database y desaparece cuando el Arduino
// confirma (su config.alarmActive pasa a false).
fun AppCompatActivity.enlazarBotonSilenciarAlarma(boton: Button) {
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            devicesViewModel.uiState.collect { estado ->
                val nodo = estado.sensorNode
                val visible = nodo != null && nodo.connection == com.example.pulsehome.model.ConnectionStatus.CONNECTED &&
                    nodo.config.alarmaActiva
                boton.visibility = if (visible) android.view.View.VISIBLE else android.view.View.GONE
                if (visible && boton.text.isNullOrEmpty()) boton.text = "Silenciar alarma"
            }
        }
    }
    boton.setOnClickListener {
        val nodo = devicesViewModel.uiState.value.sensorNode ?: return@setOnClickListener
        // Confirmación: un toque sin querer no debe callar una alarma de gas.
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("¿Silenciar la alarma de ${nodo.location}?")
            .setMessage("Antes de silenciar, revisa que no haya olor a gas ni humo. Se apaga el sonido en el dispositivo. La alerta sigue en tu celular, y si otra variable sale de rango, la alarma vuelve a sonar.")
            .setPositiveButton("Silenciar") { _, _ -> enviarSilenciar(boton, nodo.id) }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}

private fun AppCompatActivity.enviarSilenciar(boton: Button, idDispositivo: String) {
    boton.isEnabled = false
    boton.text = "Enviando orden..."
    lifecycleScope.launch {
        val resultado = enviarOrden(idDispositivo, TipoComando.ALARMA, "silence") { nodo ->
            !nodo.config.alarmaActiva
        }
        boton.isEnabled = true
        if (resultado == EstadoComando.CONFIRMADO) {
            val hora = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            android.widget.Toast.makeText(
                this@enviarSilenciar,
                "Alarma silenciada a las $hora. Si otra variable sale de rango, vuelve a sonar.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            boton.text = "Silenciar alarma"
        } else {
            boton.text = "Sin respuesta del dispositivo. Reintentar"
        }
    }
}

// Escribe una orden en la Realtime Database y espera hasta 8 segundos a que el Arduino la refleje en su
// config (la condición recibe el dispositivo ya actualizado). Devuelve CONFIRMADO o SIN_RESPUESTA.
// Sin conexión la orden queda guardada en el celular y se envía sola, pero no hay confirmación.
suspend fun AppCompatActivity.enviarOrden(
    idDispositivo: String,
    tipo: TipoComando,
    valor: String,
    reflejada: (com.example.pulsehome.model.Device) -> Boolean
): EstadoComando {
    val enLinea = devicesViewModel.uiState.value.redDisponible
    return try {
        app.comandos.enviar(idDispositivo, tipo, valor, enLinea)
        if (!enLinea) return EstadoComando.SIN_RESPUESTA
        val confirmado = kotlinx.coroutines.withTimeoutOrNull(ESPERA_CONFIRMACION_MS) {
            devicesViewModel.uiState.first { estado ->
                estado.devices.firstOrNull { it.id == idDispositivo }?.let(reflejada) == true
            }
        }
        if (confirmado != null) EstadoComando.CONFIRMADO else EstadoComando.SIN_RESPUESTA
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        EstadoComando.SIN_RESPUESTA
    }
}

private const val ESPERA_CONFIRMACION_MS = 8_000L
