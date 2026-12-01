package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.data.DevicePermissionException
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.Estacion
import com.example.pulsehome.model.EstadoComando
import com.example.pulsehome.model.TipoComando
import com.example.pulsehome.model.recomendados
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Panel de control del dispositivo que se está mirando en Inicio. Tiene:
//  - La alarma sonora: escribe una orden en la Realtime Database (users/{uid}/commands/{id}) y espera
//    hasta 8 segundos a que el Arduino la confirme dejando su estado en devices/{id}/config.
//  - Los límites de alerta (zona, temperatura, humedad y gas): son ajustes de la persona, se guardan
//    directo en devices/{id}/config y el Arduino los lee. Se pueden editar sin conexión.
//  - Un aviso cuando cambia la estación, para actualizar los límites con un toque.
//  - La pausa temporal de avisos.
class ActivadorActivity : AppCompatActivity() {

    private var actualizandoPantalla = false

    // true mientras hay una orden esperando la confirmación del dispositivo.
    private var enviando = false

    // true mientras los textos de las tarjetas muestran el aviso de dispositivo sin conexión.
    private var avisoSinConexion = false

    private lateinit var swAlarma: MaterialSwitch
    private lateinit var editor: EditorLimites
    private lateinit var tvEstadoLimites: TextView
    private lateinit var btnGuardarLimites: TextView
    private lateinit var tarjetaEstacion: LinearLayout
    private lateinit var tvEstacion: TextView
    private lateinit var tvPausa: TextView
    private lateinit var btnPausa1h: TextView
    private lateinit var btnPausa4h: TextView

    // Dispositivo cuyos límites están cargados en el editor (para no pisar lo que la persona está editando).
    private var idCargado: String? = null

    private val estacionActual: Estacion
        get() = Estacion.deMes(Calendar.getInstance().get(Calendar.MONTH) + 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_activador)
        setupBottomNav()

        swAlarma = findViewById(R.id.swAlarma)
        configurarAlarma()
        configurarPrueba()
        armarAjustes(findViewById(R.id.contenedorAjustes))

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { estado ->
                    mostrarConexionSistema(estado)
                    reflejarDispositivo(estado)
                    reflejarLimites(estado)
                }
            }
        }
    }

    private fun dispositivo(): Device? = devicesViewModel.uiState.value.sensorNode

    // ---------- Alarma ----------

    // Muestra el estado de la alarma del dispositivo. El control solo funciona con el dispositivo
    // en línea: sin conexión no hay quien reciba la orden.
    private fun reflejarDispositivo(estado: DevicesUiState) {
        val nodo = estado.sensorNode
        val puedeEnviar = nodo != null && nodo.connection == ConnectionStatus.CONNECTED
        swAlarma.isEnabled = puedeEnviar
        findViewById<android.widget.Button>(R.id.btnProbarAlarma).isEnabled = puedeEnviar
        findViewById<android.widget.Button>(R.id.btnProbarAlarma).alpha = if (puedeEnviar) 1f else 0.45f
        swAlarma.alpha = if (puedeEnviar) 1f else 0.45f
        val comando = findViewById<TextView>(R.id.tvComandoAlarma)
        if (!puedeEnviar) {
            comando.setTextColor(ContextCompat.getColor(this, R.color.ph_texto_secundario))
            comando.text = if (nodo == null) "Agrega un dispositivo para usar el panel" else "Dispositivo sin conexión"
            avisoSinConexion = true
        } else if (avisoSinConexion && !enviando) {
            // El dispositivo volvió: se borra el aviso viejo.
            comando.text = "Sin órdenes enviadas"
            avisoSinConexion = false
        }
        // Mientras se espera una confirmación no se pisa lo que el usuario acaba de tocar.
        if (enviando || nodo == null) return
        actualizandoPantalla = true
        swAlarma.isChecked = nodo.config.alarmaActiva
        val estadoAlarma = findViewById<TextView>(R.id.tvEstadoAlarma)
        if (!puedeEnviar) {
            estadoAlarma.text = "Estado desconocido"
            estadoAlarma.setTextColor(ContextCompat.getColor(this, R.color.ph_texto_secundario))
        } else {
            estadoAlarma.text = if (nodo.config.alarmaActiva) "Activada" else "Silenciada"
            estadoAlarma.setTextColor(ContextCompat.getColor(this, if (nodo.config.alarmaActiva) R.color.ph_alerta_texto else R.color.ph_normal_texto))
        }
        actualizandoPantalla = false
    }

    private fun configurarAlarma() {
        val comando = findViewById<TextView>(R.id.tvComandoAlarma)
        swAlarma.setOnClickListener {
            val activar = swAlarma.isChecked
            enviar(TipoComando.ALARMA, if (activar) "activate" else "silence", comando,
                reflejada = { it.config.alarmaActiva == activar }) {
                swAlarma.isChecked = !activar
            }
        }
    }

    // "Probar alarma": el sensor hace sonar el buzzer y prende el LED rojo 3 segundos, sin cambiar el estado
    // de la alarma. Sirve para comprobar que la orden llega y que el sensor responde.
    private fun configurarPrueba() {
        val boton = findViewById<android.widget.Button>(R.id.btnProbarAlarma)
        val comando = findViewById<TextView>(R.id.tvComandoAlarma)
        boton.setOnClickListener {
            val nodo = dispositivo()
            comando.visibility = View.VISIBLE
            if (nodo == null || nodo.connection != ConnectionStatus.CONNECTED) {
                mostrarTexto(comando, "Dispositivo sin conexión", R.color.ph_alerta_texto)
                return@setOnClickListener
            }
            if (enviando) return@setOnClickListener
            enviando = true
            boton.isEnabled = false
            mostrarEstado(comando, EstadoComando.ENVIANDO)
            lifecycleScope.launch {
                try {
                    val resultado = enviarOrden(nodo.id, TipoComando.ALARMA, "test") { true }
                    if (resultado == EstadoComando.CONFIRMADO) {
                        mostrarTexto(comando, "Prueba enviada. El sensor debe sonar 3 segundos.", R.color.ph_normal_texto)
                    } else {
                        mostrarEstado(comando, resultado)
                    }
                } finally {
                    enviando = false
                    boton.isEnabled = true
                }
            }
        }
    }

    // Envía la orden, muestra el estado y, si no se confirma, restaura el control.
    private fun enviar(
        tipo: TipoComando,
        valor: String,
        destino: TextView,
        reflejada: (Device) -> Boolean,
        alFallar: () -> Unit
    ) {
        if (actualizandoPantalla) return
        val nodo = dispositivo()
        destino.visibility = View.VISIBLE
        if (nodo == null || nodo.connection != ConnectionStatus.CONNECTED) {
            mostrarTexto(destino, "Dispositivo sin conexión", R.color.ph_alerta_texto)
            restaurar(alFallar)
            return
        }
        // Mientras se espera la confirmación del dispositivo no se acepta otra orden (evita duplicados).
        if (enviando) {
            restaurar(alFallar)
            return
        }
        enviando = true
        mostrarEstado(destino, EstadoComando.ENVIANDO)
        lifecycleScope.launch {
            try {
                val resultado = enviarOrden(nodo.id, tipo, valor, reflejada)
                mostrarEstado(destino, resultado)
                if (resultado != EstadoComando.CONFIRMADO) restaurar(alFallar)
            } finally {
                enviando = false
            }
        }
    }

    private fun restaurar(alFallar: () -> Unit) {
        actualizandoPantalla = true
        alFallar()
        actualizandoPantalla = false
    }

    private fun mostrarTexto(destino: TextView, texto: String, color: Int) {
        destino.setTextColor(ContextCompat.getColor(this, color))
        destino.text = texto
    }

    private fun mostrarEstado(destino: TextView, estado: EstadoComando) {
        val color = when (estado) {
            EstadoComando.CONFIRMADO -> R.color.ph_normal_texto
            EstadoComando.SIN_RESPUESTA -> R.color.ph_atencion
            EstadoComando.ENVIANDO -> R.color.ph_texto_secundario
        }
        mostrarTexto(destino, estado.etiqueta, color)
    }

    // ---------- Límites, estación y pausa (armados por código) ----------

    private fun tarjeta(titulo: String): Pair<LinearLayout, LinearLayout> {
        val tarjeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fondoRedondeado(R.color.ph_superficie, 12)
            setPadding(dpPx(16), dpPx(16), dpPx(16), dpPx(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpPx(16) }
        }
        tarjeta.addView(TextView(this).apply {
            text = titulo
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ActivadorActivity, R.color.ph_texto))
        })
        return tarjeta to tarjeta
    }

    private fun armarAjustes(contenedor: LinearLayout) {
        // Aviso de cambio de estación. Solo se ve cuando los límites eran los recomendados de otra estación.
        val (estacion, _) = tarjeta("Cambió la estación")
        tarjetaEstacion = estacion
        tvEstacion = TextView(this).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@ActivadorActivity, R.color.ph_texto_secundario))
            setPadding(0, dpPx(8), 0, dpPx(8))
        }
        estacion.addView(tvEstacion)
        val filaEstacion = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        filaEstacion.addView(botonPh("Actualizar límites") { aplicarRecomendadosDeEstacion() })
        filaEstacion.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dpPx(8), 1) })
        filaEstacion.addView(botonPh("Ahora no", R.color.ph_superficie_alta) { descartarAvisoEstacion() })
        estacion.addView(filaEstacion)
        estacion.visibility = View.GONE
        contenedor.addView(estacion)

        // Límites de alerta.
        val (limites, _) = tarjeta("Límites de alerta")
        editor = EditorLimites(this)
        editor.alCambiar = {
            if (::btnGuardarLimites.isInitialized) btnGuardarLimites.text = "Guardar límites"
        }
        limites.addView(editor.vista.apply { setPadding(0, dpPx(8), 0, 0) })
        btnGuardarLimites = botonPh("Guardar límites") { guardarLimites() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpPx(16) }
        }
        limites.addView(btnGuardarLimites)
        tvEstadoLimites = TextView(this).apply {
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@ActivadorActivity, R.color.ph_texto_secundario))
            setPadding(0, dpPx(8), 0, 0)
        }
        limites.addView(tvEstadoLimites)
        contenedor.addView(limites)

        // Pausa temporal de avisos.
        val (pausa, _) = tarjeta("Pausar avisos")
        pausa.addView(TextView(this).apply {
            text = "Útil para cocinar o ventilar sin recibir avisos. El gas y la temperatura crítica nunca se pausan."
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@ActivadorActivity, R.color.ph_texto_secundario))
            setPadding(0, dpPx(4), 0, dpPx(8))
        })
        val filaPausa = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        // Los botones de duración son grises y el elegido se pinta de azul (ver mostrarPausa).
        btnPausa1h = botonPh("1 hora", R.color.ph_superficie_alta) { pausarAvisos(60) }
        btnPausa4h = botonPh("4 horas", R.color.ph_superficie_alta) { pausarAvisos(240) }
        filaPausa.addView(btnPausa1h)
        filaPausa.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dpPx(8), 1) })
        filaPausa.addView(btnPausa4h)
        filaPausa.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dpPx(8), 1) })
        filaPausa.addView(botonPh("Reanudar", R.color.ph_superficie_alta) { pausarAvisos(0) })
        pausa.addView(filaPausa)
        tvPausa = TextView(this).apply {
            textSize = 12f
            setPadding(0, dpPx(8), 0, 0)
        }
        pausa.addView(tvPausa)
        contenedor.addView(pausa)
        mostrarPausa()
    }

    // Carga los límites del dispositivo en el editor solo cuando cambia de dispositivo.
    private fun reflejarLimites(estado: DevicesUiState) {
        val nodo = estado.sensorNode
        btnGuardarLimites.alpha = if (nodo == null) 0.5f else 1f
        if (nodo == null) {
            tvEstadoLimites.text = "Agrega un dispositivo para configurar sus límites."
            tarjetaEstacion.visibility = View.GONE
            idCargado = null
            return
        }
        if (idCargado != nodo.id) {
            idCargado = nodo.id
            editor.cargar(nodo.config.zona, nodo.limites)
            tvEstadoLimites.text = "Dispositivo: ${nodo.name}"
        }
        mostrarAvisoEstacion(nodo)
    }

    private fun guardarLimites() {
        val nodo = dispositivo() ?: return
        val limites = editor.revisarParaGuardar()
        if (limites == null) {
            if (editor.advertenciasMostradas) btnGuardarLimites.text = "Guardar de todos modos"
            return
        }
        val enLinea = devicesViewModel.uiState.value.redDisponible
        lifecycleScope.launch {
            try {
                val enviado = app.configuracion.guardar(nodo.id, editor.zona(), limites, enLinea)
                tvEstadoLimites.setTextColor(ContextCompat.getColor(this@ActivadorActivity, R.color.ph_normal_texto))
                tvEstadoLimites.text = if (enviado) "Límites guardados" else "Sin conexión: se enviarán al volver internet"
            } catch (e: DevicePermissionException) {
                avisoLimites("Las reglas de la base rechazaron los límites. Revisa que estén publicadas.")
            } catch (e: IllegalArgumentException) {
                avisoLimites(e.message ?: "Datos no válidos.")
            } catch (e: Exception) {
                avisoLimites("No se pudo guardar: ${e.message}")
            }
        }
    }

    private fun avisoLimites(texto: String) {
        tvEstadoLimites.setTextColor(ContextCompat.getColor(this, R.color.ph_alerta_texto))
        tvEstadoLimites.text = texto
    }

    // ---------- Aviso de cambio de estación ----------

    // Se ofrece actualizar solo si los límites actuales son los recomendados de otra estación de la misma
    // zona (la persona no los personalizó) y no coinciden con los de la estación actual.
    private fun mostrarAvisoEstacion(nodo: Device) {
        val zona = nodo.config.zona
        val actuales = recomendados(zona ?: run { tarjetaEstacion.visibility = View.GONE; return }, estacionActual)
        val descartado = app.ajustes.estacionDescartada(nodo.id) == estacionActual.name
        val eranDeOtraEstacion = Estacion.entries.any { it != estacionActual && recomendados(zona, it) == nodo.limites }
        val mostrar = !descartado && nodo.limites != actuales && eranDeOtraEstacion
        tarjetaEstacion.visibility = if (mostrar) View.VISIBLE else View.GONE
        if (mostrar) {
            tvEstacion.text = "Llegó ${estacionActual.etiqueta}. ¿Actualizar los límites a los recomendados " +
                "para ${zona.etiqueta} en ${estacionActual.etiqueta}?"
        }
    }

    private fun aplicarRecomendadosDeEstacion() {
        val nodo = dispositivo() ?: return
        val zona = nodo.config.zona ?: return
        editor.cargar(zona, recomendados(zona, estacionActual))
        guardarLimites()
        tarjetaEstacion.visibility = View.GONE
    }

    private fun descartarAvisoEstacion() {
        val nodo = dispositivo() ?: return
        app.ajustes.descartarEstacion(nodo.id, estacionActual.name)
        tarjetaEstacion.visibility = View.GONE
    }

    // ---------- Pausa de avisos ----------

    private fun pausarAvisos(minutos: Int) {
        app.ajustes.avisosPausadosHasta = if (minutos <= 0) 0L else System.currentTimeMillis() + minutos * 60_000L
        app.ajustes.avisosPausadosMinutos = if (minutos <= 0) 0 else minutos
        mostrarPausa()
    }

    private fun mostrarPausa() {
        val hasta = app.ajustes.avisosPausadosHasta
        val pausados = app.ajustes.avisosPausados()
        val minutos = app.ajustes.avisosPausadosMinutos
        btnPausa1h.background = fondoRedondeado(if (pausados && minutos == 60) R.color.ph_primario else R.color.ph_superficie_alta, 12)
        btnPausa4h.background = fondoRedondeado(if (pausados && minutos == 240) R.color.ph_primario else R.color.ph_superficie_alta, 12)
        if (pausados) {
            tvPausa.setTextColor(ContextCompat.getColor(this, R.color.ph_atencion))
            tvPausa.text = "Avisos pausados hasta las ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(hasta))}"
        } else {
            tvPausa.setTextColor(ContextCompat.getColor(this, R.color.ph_normal_texto))
            tvPausa.text = "Avisos activos"
        }
    }
}
