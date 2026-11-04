package com.example.pulsehome

import android.os.Build
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.EstadoComando
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.TipoComando
import kotlinx.coroutines.launch
import com.example.pulsehome.data.Ajustes
import com.example.pulsehome.data.SesionHogar
import com.example.pulsehome.ui.viewModel.ConexionSistema
import com.example.pulsehome.ui.viewModel.DevicesUiState

// Funciones comunes a las pantallas secundarias (las que se abren desde Perfil, Dispositivos,
// Historial, etc. y tienen una flecha para volver).

val AppCompatActivity.app: PulseHomeApp
    get() = application as PulseHomeApp

val AppCompatActivity.ajustes: Ajustes
    get() = app.ajustes

val AppCompatActivity.sesion: SesionHogar
    get() = app.sesion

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
        ConexionSistema.NODO_SIN_CONEXION -> "Sensor de la casa sin conexión" to R.color.ph_atencion
        ConexionSistema.SIN_CONEXION -> "Sin conexión" to R.color.ph_alerta_texto
    }
    vista.text = texto
    vista.setTextColor(ContextCompat.getColor(this, color))
    if (estado.conexion == ConexionSistema.CONECTADO) app.quitarAvisoNodoSinConexion()
    mostrarEtiquetaDemostracion(vista)
    mostrarSensorConectado(vista, estado.conexion)
    mostrarAvisoActuadores(vista, estado.conexion == ConexionSistema.CONECTADO)
    // La línea "Alarma activa" también debe cambiar cuando solo cambia la alarma (por ejemplo al
    // silenciarla), no solo cuando cambia la conexión. Se guarda la última conexión y se observa una vez.
    vista.tag = estado.conexion
    if (vista.getTag(R.id.tvConexion) == null) {
        vista.setTag(R.id.tvConexion, true)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.sesion.actuadores.collect {
                    val conexion = vista.tag as? ConexionSistema ?: return@collect
                    mostrarAvisoActuadores(vista, conexion == ConexionSistema.CONECTADO)
                }
            }
        }
    }
}

// Etiqueta fija bajo el texto de conexión mientras los datos sean simulados: nadie debe confundir
// una lectura inventada con la de un sensor real, y menos en una app de gas.
private fun AppCompatActivity.mostrarEtiquetaDemostracion(conexion: TextView) {
    if (!com.example.pulsehome.model.Modo.DATOS_SIMULADOS) return
    val padre = conexion.parent as? android.widget.LinearLayout ?: return
    if (padre.findViewWithTag<TextView>("etiquetaDemo") != null) return
    // Ancho mínimo fijo: así las líneas que se agregan debajo no se cortan cuando el texto principal es corto.
    padre.minimumWidth = (200 * resources.displayMetrics.density).toInt()
    val etiqueta = TextView(this).apply {
        tag = "etiquetaDemo"
        textSize = 12f
        gravity = android.view.Gravity.END
        text = "Datos simulados (demo)"
        setTextColor(ContextCompat.getColor(this@mostrarEtiquetaDemostracion, R.color.ph_texto_secundario))
    }
    padre.addView(etiqueta, padre.indexOfChild(conexion) + 1)
}

// Dice qué sensor está conectado, para que cualquier persona sepa de dónde vienen los datos.
// Solo aparece cuando el sensor de la casa está en línea; si no, el texto de conexión ya avisa.
private fun AppCompatActivity.mostrarSensorConectado(conexion: TextView, estado: ConexionSistema) {
    val padre = conexion.parent as? android.widget.LinearLayout ?: return
    var linea = padre.findViewWithTag<TextView>("sensorConectado")
    if (linea == null) {
        linea = TextView(this).apply {
            tag = "sensorConectado"
            textSize = 12f
            gravity = android.view.Gravity.END
            setTextColor(ContextCompat.getColor(this@mostrarSensorConectado, R.color.ph_texto_secundario))
        }
        padre.addView(linea, padre.indexOfChild(conexion) + 1)
    }
    // Con el sensor en línea dice cuál es. Si no, da la pista más probable para arreglarlo.
    val esSensor = app.ajustes.config.value.rol == com.example.pulsehome.model.Rol.NODO_SENSOR
    linea.text = when {
        // El celular que hace de sensor no debe pedir que se revise a sí mismo.
        esSensor && estado != ConexionSistema.SIN_CONEXION -> "Este celular es el sensor"
        else -> textoSensor(estado)
    }
}

private fun textoSensor(estado: ConexionSistema): String =
    when (estado) {
        ConexionSistema.CONECTADO -> "Sensor de la casa conectado"
        ConexionSistema.NODO_SIN_CONEXION ->
            "Revisa internet y código de hogar"
        ConexionSistema.SIN_CONEXION -> "Revisa tu conexión a internet"
    }

// Guía de tres pasos para quien usa la app por primera vez. Se muestra sola una vez y después
// se puede abrir desde Perfil. alCerrar corre cuando se cierra el diálogo, o de inmediato si no se muestra.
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
            "1. Crea tu cuenta en los dos celulares y escribe el mismo código de hogar en ambos.\n\n" +
                "2. En uno elige \"Vigilar la casa\" (el del familiar) y en el otro \"Medir en la casa\" (hace de sensor).\n\n" +
                "3. Espera el mensaje \"Sensor de la casa conectado\" bajo el estado. Si no aparece, revisa el código y el internet de ambos."
        )
        .setPositiveButton("Entendido") { _, _ -> cierre() }
        .setOnCancelListener { cierre() }
        .show()
}

// Debajo del texto de conexión muestra "Alarma activa" cuando la alarma del nodo está sonando.
// Así se ve en Inicio y en los detalles, no solo en el Panel de control. Se oculta cuando todo está normal.
// Si el nodo no está conectado, la configuración retenida del broker puede ser vieja, así que no se muestra.
private fun AppCompatActivity.mostrarAvisoActuadores(conexion: TextView, nodoConectado: Boolean) {
    val padre = conexion.parent as? android.widget.LinearLayout ?: return
    var aviso = padre.findViewWithTag<TextView>("avisoActuadores")
    val a = app.sesion.actuadores.value
    val partes = listOfNotNull(
        if (a.alarmaActiva && nodoConectado) "Alarma activa" else null
    )
    if (partes.isEmpty()) {
        aviso?.visibility = android.view.View.GONE
        return
    }
    if (aviso == null) {
        aviso = TextView(this).apply {
            tag = "avisoActuadores"
            gravity = android.view.Gravity.END
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@mostrarAvisoActuadores, R.color.ph_atencion))
        }
        padre.addView(aviso, padre.indexOfChild(conexion) + 1)
    }
    aviso.text = partes.joinToString(" · ")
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

// Nombre real del celular donde corre la app (por ejemplo "Xiaomi 23129RAA4G"). Se usa en las
// pantallas de Dispositivos para que la lista y el detalle muestren el mismo nombre.
fun nombreDelCelular(): String {
    val fabricante = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val modelo = Build.MODEL
    return if (modelo.startsWith(fabricante, ignoreCase = true)) modelo else "$fabricante $modelo"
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


// Botón "Silenciar alarma" de la pantalla de Inicio. Solo lo ve el monitor y solo mientras la
// alarma del sensor está sonando. Manda la orden de silenciar y desaparece cuando el sensor confirma.
fun AppCompatActivity.enlazarBotonSilenciarAlarma(boton: Button) {
    val esMonitor = app.ajustes.config.value.rol == Rol.MONITOR
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            app.sesion.actuadores.collect { a ->
                val visible = esMonitor && a.alarmaActiva
                boton.visibility = if (visible) android.view.View.VISIBLE else android.view.View.GONE
                if (visible) {
                    boton.isEnabled = true
                    boton.text = "Silenciar alarma de la casa"
                }
            }
        }
    }
    boton.setOnClickListener {
        // Confirmación: un toque sin querer no debe callar una alarma de gas.
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("¿Silenciar la alarma de la casa?")
            .setMessage("Se apaga el sonido en el celular sensor. La alerta sigue en tu celular, y si otra variable sale de rango, la alarma vuelve a sonar.")
            .setPositiveButton("Silenciar") { _, _ -> enviarSilenciar(boton) }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}

private fun AppCompatActivity.enviarSilenciar(boton: Button) {
    run {
        boton.isEnabled = false
        boton.text = "Enviando orden..."
        lifecycleScope.launch {
            val resultado = app.sesion.enviarComando(TipoComando.ALARMA, "silenciar")
            if (resultado == EstadoComando.CONFIRMADO) {
                val hora = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                android.widget.Toast.makeText(
                    this@enviarSilenciar,
                    "Alarma silenciada a las $hora. Si otra variable sale de rango, vuelve a sonar.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
            if (resultado != EstadoComando.CONFIRMADO) {
                boton.isEnabled = true
                boton.text = "Sin respuesta del sensor. Reintentar"
            }
        }
    }
}
