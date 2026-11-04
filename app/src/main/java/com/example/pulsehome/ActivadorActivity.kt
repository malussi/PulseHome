package com.example.pulsehome

import android.os.Bundle
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.ActuadoresNodo
import com.example.pulsehome.model.Escenario
import com.example.pulsehome.model.EstadoComando
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.TipoComando
import com.example.pulsehome.model.esCodigoDebil
import com.example.pulsehome.model.esCodigoHogarValido
import com.example.pulsehome.model.generarCodigoHogar
import com.example.pulsehome.model.textoActividad
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Pantalla Activador.
//  - En el celular MONITOR, cada control envía una orden por MQTT y espera la confirmación
//    del nodo (hasta 5 s). Si no llega, el control vuelve a su valor anterior.
//  - En el celular NODO SENSOR SIMULADO, los controles quedan bloqueados y muestran el estado
//    que el nodo tiene después de recibir las órdenes.
class ActivadorActivity : AppCompatActivity() {

    private val app get() = application as PulseHomeApp
    private var rolActual = Rol.MONITOR
    private var actualizandoPantalla = false

    private lateinit var swAlarma: MaterialSwitch
    private lateinit var deslizador: Slider
    private lateinit var grupoEscenario: RadioGroup

    // true mientras hay una orden esperando la confirmación del nodo.
    private var enviando = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_activador)
        setupBottomNav()

        swAlarma = findViewById(R.id.swAlarma)
        deslizador = findViewById(R.id.sliderUmbralGas)
        grupoEscenario = findViewById(R.id.rgEscenario)

        configurarRol()
        configurarAlarma()
        configurarUmbralGas()
        configurarEscenario()
        configurarCodigoHogar()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { app.sesion.enLinea.collect { mostrarConexion(it) } }
                // Cada segundo se actualiza "hace X s" en el texto de diagnóstico.
                launch {
                    while (true) {
                        refrescarDetalleConexion()
                        delay(1_000)
                    }
                }
                launch { app.sesion.actuadores.collect { reflejarActuadores(it) } }
                launch { app.ajustes.config.collect { aplicarRol(it.rol, it.codigoHogar) } }
            }
        }
    }

    // ---------- Rol y conexión ----------

    private fun configurarRol() {
        findViewById<RadioGroup>(R.id.rgRol).setOnCheckedChangeListener { _, id ->
            if (actualizandoPantalla) return@setOnCheckedChangeListener
            val rol = if (id == R.id.rbRolNodo) Rol.NODO_SENSOR else Rol.MONITOR
            app.ajustes.guardarRol(rol)
            app.cuenta.guardarHogar(rol, app.ajustes.config.value.codigoHogar)
        }
    }

    private fun aplicarRol(rol: Rol, codigo: String) {
        rolActual = rol
        actualizandoPantalla = true
        findViewById<RadioButton>(
            if (rol == Rol.NODO_SENSOR) R.id.rbRolNodo else R.id.rbRolMonitor
        ).isChecked = true
        findViewById<EditText>(R.id.etCodigoHogar).apply {
            if (text.toString() != codigo && !hasFocus()) setText(codigo)
        }
        actualizandoPantalla = false

        // El nodo solo recibe órdenes: los controles se bloquean.
        val puedeEnviar = rol == Rol.MONITOR
        swAlarma.isEnabled = puedeEnviar
        deslizador.isEnabled = puedeEnviar
        for (i in 0 until grupoEscenario.childCount) grupoEscenario.getChildAt(i).isEnabled = puedeEnviar
        val mensaje = if (puedeEnviar) "" else "Esperando órdenes del monitor"
        listOf(R.id.tvComandoAlarma, R.id.tvComandoUmbral).forEach {
            findViewById<TextView>(it).apply {
                setTextColor(ContextCompat.getColor(this@ActivadorActivity, R.color.ph_texto_secundario))
                text = mensaje
                // Sin mensaje, la línea se oculta del todo para no dejar un hueco vacío en la tarjeta.
                visibility = if (mensaje.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            }
        }
    }

    private fun mostrarConexion(enLinea: Boolean) {
        val conexion = findViewById<TextView>(R.id.tvConexion)
        val detalle = findViewById<TextView>(R.id.tvEstadoMqtt)
        if (enLinea) {
            conexion.text = "Conectado al servidor"
            conexion.setTextColor(ContextCompat.getColor(this, R.color.ph_normal_texto))
        } else {
            conexion.text = "Sin conexión"
            conexion.setTextColor(ContextCompat.getColor(this, R.color.ph_alerta_texto))
        }
        refrescarDetalleConexion()
    }

    // Texto pequeño bajo el rol: estado de la conexión y cuándo fue la última actividad.
    private fun refrescarDetalleConexion() {
        val detalle = findViewById<TextView>(R.id.tvEstadoMqtt)
        detalle.text = if (app.sesion.enLinea.value) {
            "Conexión cifrada (TLS) activa · " + textoActividad(
                app.ajustes.config.value.rol, app.sesion.ultimaActividad.value, System.currentTimeMillis()
            )
        } else {
            "Sin conexión con el servidor. Reintentando automáticamente..."
        }
    }

    // Muestra en pantalla el estado vigente de los actuadores.
    private fun reflejarActuadores(a: ActuadoresNodo) {
        actualizandoPantalla = true
        swAlarma.isChecked = a.alarmaActiva
        findViewById<TextView>(R.id.tvEstadoAlarma).text = if (a.alarmaActiva) "Activada" else "Silenciada"
        // El slider avanza de a stepSize: se redondea para que un valor intermedio no cause error.
        val paso = deslizador.stepSize
        val redondeado = Math.round(a.umbralGasPorcentaje / paso) * paso
        deslizador.value = redondeado.coerceIn(deslizador.valueFrom, deslizador.valueTo)
        findViewById<TextView>(R.id.tvValorUmbralGas).text = "${a.umbralGasPorcentaje} % del límite de explosión"
        val idEscenario = when (a.escenario) {
            Escenario.TEMPERATURA_ALTA -> R.id.rbEscenarioTemperaturaAlta
            Escenario.HUMEDAD_BAJA -> R.id.rbEscenarioHumedadBaja
            Escenario.FUGA_GAS -> R.id.rbEscenarioFugaGas
            Escenario.INCENDIO -> R.id.rbEscenarioIncendio
            Escenario.NORMAL -> R.id.rbEscenarioNormal
            null -> R.id.rbEscenarioAuto
        }
        grupoEscenario.check(idEscenario)
        findViewById<TextView>(R.id.tvEscenarioActual).text =
            "Situación elegida: ${a.escenario?.etiqueta ?: "automática (cambia sola)"}"
        actualizandoPantalla = false
    }

    // ---------- Controles del monitor ----------

    private fun configurarAlarma() {
        val comando = findViewById<TextView>(R.id.tvComandoAlarma)
        swAlarma.setOnClickListener {
            val activar = swAlarma.isChecked
            enviar(TipoComando.ALARMA, if (activar) "activar" else "silenciar", comando) {
                swAlarma.isChecked = !activar
            }
        }
    }

    private fun configurarUmbralGas() {
        val valor = findViewById<TextView>(R.id.tvValorUmbralGas)
        val comando = findViewById<TextView>(R.id.tvComandoUmbral)
        var anterior = deslizador.value

        deslizador.addOnChangeListener { _, nuevo, _ ->
            if (!actualizandoPantalla) valor.text = "${nuevo.toInt()} % del límite de explosión"
        }
        deslizador.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                anterior = app.sesion.actuadores.value.umbralGasPorcentaje.toFloat()
            }

            override fun onStopTrackingTouch(slider: Slider) {
                val elegido = slider.value.toInt()
                enviar(TipoComando.UMBRAL_GAS, elegido.toString(), comando) {
                    slider.value = anterior
                    valor.text = "${anterior.toInt()} % del límite de explosión"
                }
            }
        })
    }

    private fun configurarEscenario() {
        val comando = findViewById<TextView>(R.id.tvEscenarioActual)
        grupoEscenario.setOnCheckedChangeListener { _, id ->
            if (actualizandoPantalla || id == -1) return@setOnCheckedChangeListener
            val clave = when (id) {
                R.id.rbEscenarioTemperaturaAlta -> Escenario.TEMPERATURA_ALTA.clave
                R.id.rbEscenarioHumedadBaja -> Escenario.HUMEDAD_BAJA.clave
                R.id.rbEscenarioFugaGas -> Escenario.FUGA_GAS.clave
                R.id.rbEscenarioIncendio -> Escenario.INCENDIO.clave
                R.id.rbEscenarioNormal -> Escenario.NORMAL.clave
                else -> "auto"
            }
            enviar(TipoComando.ESCENARIO, clave, comando) {
                reflejarActuadores(app.sesion.actuadores.value)
            }
        }
    }

    // Envía la orden, muestra el estado y, si no se confirma, restaura el control.
    private fun enviar(
        tipo: TipoComando,
        valor: String,
        destino: TextView,
        alFallar: () -> Unit
    ) {
        if (rolActual != Rol.MONITOR) return
        destino.visibility = android.view.View.VISIBLE
        // Sin conexión con el broker no tiene sentido esperar una respuesta.
        if (!app.sesion.enLinea.value) {
            destino.setTextColor(ContextCompat.getColor(this, R.color.ph_alerta_texto))
            destino.text = "Sin conexión con el servidor"
            actualizandoPantalla = true
            alFallar()
            actualizandoPantalla = false
            return
        }
        // Mientras se espera la confirmación del nodo no se acepta otra orden (evita duplicados).
        if (enviando) {
            actualizandoPantalla = true
            alFallar()
            actualizandoPantalla = false
            return
        }
        enviando = true
        mostrarEstado(destino, EstadoComando.ENVIANDO)
        lifecycleScope.launch {
            try {
                val resultado = app.sesion.enviarComando(tipo, valor)
                mostrarEstado(destino, resultado)
                if (resultado != EstadoComando.CONFIRMADO) {
                    actualizandoPantalla = true
                    alFallar()
                    actualizandoPantalla = false
                }
            } finally {
                enviando = false
            }
        }
    }

    private fun mostrarEstado(destino: TextView, estado: EstadoComando) {
        val color = when (estado) {
            EstadoComando.CONFIRMADO -> R.color.ph_normal_texto
            EstadoComando.RECHAZADO -> R.color.ph_alerta_texto
            EstadoComando.SIN_RESPUESTA -> R.color.ph_atencion
            EstadoComando.ENVIANDO -> R.color.ph_texto_secundario
        }
        destino.setTextColor(ContextCompat.getColor(this, color))
        destino.text = estado.etiqueta
    }

    // ---------- Código de hogar ----------

    private fun configurarCodigoHogar() {
        val campo = findViewById<EditText>(R.id.etCodigoHogar)
        val mensaje = findViewById<TextView>(R.id.tvErrorCodigoHogar)

        findViewById<MaterialButton>(R.id.btnGuardarCodigoHogar).setOnClickListener {
            val codigo = campo.text.toString().trim().uppercase()
            if (esCodigoHogarValido(codigo) && esCodigoDebil(codigo)) {
                mensaje.setTextColor(ContextCompat.getColor(this, R.color.ph_alerta_texto))
                mensaje.text = "Ese código es muy fácil de adivinar. Mezcla letras y números"
            } else if (esCodigoHogarValido(codigo) && app.ajustes.guardarCodigo(codigo)) {
                app.cuenta.guardarHogar(app.ajustes.config.value.rol, codigo)
                campo.setText(codigo)
                mensaje.setTextColor(ContextCompat.getColor(this, R.color.ph_normal_texto))
                mensaje.text = "Código guardado. Reconectando..."
            } else {
                mensaje.setTextColor(ContextCompat.getColor(this, R.color.ph_alerta_texto))
                mensaje.text = "Usa entre 6 y 32 letras, números o guion, sin espacios ni símbolos"
            }
        }
        findViewById<MaterialButton>(R.id.btnGenerarCodigoHogar).setOnClickListener {
            val codigo = generarCodigoHogar()
            if (app.ajustes.guardarCodigo(codigo)) {
                app.cuenta.guardarHogar(app.ajustes.config.value.rol, codigo)
                campo.setText(codigo)
                mensaje.setTextColor(ContextCompat.getColor(this, R.color.ph_normal_texto))
                mensaje.text = "Código nuevo: $codigo. Escríbelo igual en el otro celular."
            }
        }
    }
}
