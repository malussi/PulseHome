package com.example.pulsehome

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.Toast
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.SensorStatus
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.puntoDeRocio
import com.example.pulsehome.model.riesgoDeCondensacion
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.badgeLabel
import com.example.pulsehome.ui.viewModel.formatLimit
import com.example.pulsehome.ui.viewModel.formatResumen
import com.example.pulsehome.ui.viewModel.resumenDeLecturas
import com.example.pulsehome.ui.viewModel.rangoSeguroDe
import com.example.pulsehome.ui.viewModel.formatTime
import com.example.pulsehome.ui.viewModel.formatVariation
import com.example.pulsehome.ui.viewModel.formatValue
import com.example.pulsehome.ui.viewModel.statusLabel
import com.example.pulsehome.ui.viewModel.textoGas
import com.example.pulsehome.ui.viewModel.timeAgo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

// Las tres pantallas de detalle (temperatura, humedad y gas) tienen los mismos ids,
// así que comparten esta clase base y solo cambian el layout y la variable que muestran.
abstract class SensorDetailActivity : AppCompatActivity() {

    protected abstract val layoutRes: Int
    protected abstract val variable: SensorVariable
    protected abstract val previousScreen: Class<*>
    protected abstract val nextScreen: Class<*>

    // Texto que se comparte: se actualiza con cada lectura nueva.
    private var textoParaCompartir: String? = null

    // Últimas lecturas guardadas en el historial (una por minuto) y el último estado dibujado.
    private var historial: List<com.example.pulsehome.model.SensorReading> = emptyList()
    private var ultimoEstado: DevicesUiState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(layoutRes)
        setupBottomNav()

        findViewById<ImageView>(R.id.imgVolver).setOnClickListener { finish() }
        findViewById<ImageView>(R.id.imgAnterior).setOnClickListener { goTo(previousScreen) }
        findViewById<ImageView>(R.id.imgSiguiente).setOnClickListener { goTo(nextScreen) }

        findViewById<ImageView>(R.id.imgCompartir).setOnClickListener { compartir() }
        findViewById<ImageView>(R.id.imgMas).setOnClickListener { mostrarMenu(it) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Se redibuja también cada 15 s para que el "hace X" avance solo.
                val reloj = flow { while (true) { emit(Unit); delay(15_000L) } }
                combine(devicesViewModel.uiState, reloj) { estado, _ -> estado }
                    .collect { render(it) }
            }
        }

        // El historial se lee al abrir la pantalla y luego una vez por minuto, que es cada cuánto el sensor guarda un dato.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val id = devicesViewModel.uiState.value.sensorNode?.id
                    if (id != null) {
                        historial = app.historial.ultimas(id)
                        ultimoEstado?.let { render(it) }
                    }
                    delay(if (id == null) 2_000L else 60_000L)
                }
            }
        }
    }

    // Lecturas que se muestran en el resumen y el gráfico: el historial de la última hora si existe,
    // y si no, las lecturas de esta sesión.
    private fun lecturasMostradas(state: DevicesUiState) =
        if (historial.size >= 2) historial else state.lecturas

    // Abre el selector de apps de Android para enviar la lectura como texto.
    private fun compartir() {
        val texto = textoParaCompartir
        if (texto == null) {
            Toast.makeText(this, "Aún no hay una lectura para compartir", Toast.LENGTH_SHORT).show()
            return
        }
        val envio = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, texto)
        startActivity(Intent.createChooser(envio, "Compartir lectura"))
    }

    // Menú de los tres puntos: atajos a otras pantallas relacionadas con el sensor.
    private fun mostrarMenu(ancla: View) {
        PopupMenu(this, ancla).apply {
            menu.add(0, 1, 0, "Ver historial de alertas")
            menu.add(0, 2, 1, "Ver dispositivo")
            menu.add(0, 3, 2, "Control de notificaciones")
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> startActivity(
                        Intent(this@SensorDetailActivity, HistorialActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                    2 -> {
                        val nodo = devicesViewModel.uiState.value.sensorNode
                        if (nodo == null) {
                            Toast.makeText(this@SensorDetailActivity, "Aún no hay dispositivos", Toast.LENGTH_SHORT).show()
                        } else {
                            startActivity(DetalleDispositivoActivity.crearIntent(this@SensorDetailActivity, nodo.id))
                        }
                    }
                    else -> startActivity(
                        Intent(this@SensorDetailActivity, ConfigNotificacionesActivity::class.java)
                    )
                }
                true
            }
            show()
        }
    }

    // Debajo de la variación muestra el mínimo, el promedio y el máximo de las últimas lecturas:
    // es la "evolución reciente" de la variable. Se agrega por código junto a tvVariacion.
    private fun mostrarResumenLecturas(state: DevicesUiState) {
        // tvVariacion está dentro de una tarjeta que está dentro de una fila. El resumen y el gráfico van
        // debajo de esa fila, en el contenedor vertical de la tarjeta de lectura.
        val fila = findViewById<TextView>(R.id.tvVariacion).parent?.parent as? View ?: return
        val padre = fila.parent as? android.widget.LinearLayout ?: return
        var vista = padre.findViewWithTag<TextView>("resumenLecturas")
        if (vista == null) {
            vista = TextView(this).apply {
                tag = "resumenLecturas"
                textSize = 12f
                setPadding(0, (8 * resources.displayMetrics.density).toInt(), 0, 0)
                setTextColor(ContextCompat.getColor(this@SensorDetailActivity, R.color.ph_texto_oscuro_secundario))
            }
            padre.addView(vista, padre.indexOfChild(fila) + 1)
        }
        vista.text = formatResumen(variable, resumenDeLecturas(variable, lecturasMostradas(state)))
        mostrarGrafico(padre, vista, state)
        mostrarCondensacion(padre, vista, state)
    }

    // Solo en Humedad: riesgo de condensación y moho, calculado con la temperatura y la humedad del
    // mismo dispositivo (punto de rocío). Se agrega por código bajo el resumen, igual que el gráfico.
    private fun mostrarCondensacion(padre: android.widget.LinearLayout, resumen: TextView, state: DevicesUiState) {
        if (variable != SensorVariable.HUMIDITY) return
        var linea = padre.findViewWithTag<TextView>("riesgoCondensacion")
        if (linea == null) {
            linea = TextView(this).apply {
                tag = "riesgoCondensacion"
                textSize = 12f
                setPadding(0, (8 * resources.displayMetrics.density).toInt(), 0, 0)
                setTextColor(ContextCompat.getColor(this@SensorDetailActivity, R.color.ph_texto_oscuro_secundario))
            }
            // Va después del gráfico y de su leyenda.
            val ancla = padre.findViewWithTag<android.view.View>("leyendaGrafico")
                ?: padre.findViewWithTag<android.view.View>("graficoLecturas")
            padre.addView(linea, if (ancla != null) padre.indexOfChild(ancla) + 1 else padre.indexOfChild(resumen) + 1)
        }
        val nodo = state.sensorNode
        val lectura = nodo?.reading
        linea.text = if (nodo == null || lectura == null || nodo.connection != com.example.pulsehome.model.ConnectionStatus.CONNECTED) {
            "Riesgo de condensación: sin datos actuales"
        } else {
            val rocio = puntoDeRocio(lectura.temperatureCelsius, lectura.relativeHumidity)
            "Riesgo de condensación: ${riesgoDeCondensacion(lectura.temperatureCelsius, lectura.relativeHumidity).etiqueta} " +
                "(punto de rocío ${String.format(java.util.Locale.getDefault(), "%.1f", rocio)} °C). " +
                "Un muro o ventana más fría que eso se moja."
        }
    }

    // Gráfico de las últimas lecturas (hasta 20), debajo del resumen. Se agrega por código igual que el resumen.
    private fun mostrarGrafico(padre: android.widget.LinearLayout, resumen: TextView, state: DevicesUiState) {
        var grafico = padre.findViewWithTag<GraficoLecturas>("graficoLecturas")
        if (grafico == null) {
            grafico = GraficoLecturas(this).apply {
                tag = "graficoLecturas"
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            }
            padre.addView(grafico, padre.indexOfChild(resumen) + 1)
        }
        // Leyenda: dice de qué horas son los puntos, para no confundir un dato viejo con uno actual.
        var leyenda = padre.findViewWithTag<TextView>("leyendaGrafico")
        if (leyenda == null) {
            leyenda = TextView(this).apply {
                tag = "leyendaGrafico"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@SensorDetailActivity, R.color.ph_texto_oscuro_secundario))
            }
            padre.addView(leyenda, padre.indexOfChild(grafico) + 1)
        }
        val lecturas = lecturasMostradas(state)
        leyenda.text = when {
            lecturas.size < 2 -> ""
            historial.size >= 2 ->
                "Historial: ${lecturas.size} lecturas, de ${formatTime(lecturas.first().measuredAtMillis)} a " +
                    "${formatTime(lecturas.last().measuredAtMillis)} (una por minuto)"
            else -> "Lecturas de esta sesión (una cada pocos segundos)"
        }
        grafico.actualizar(lecturas.map { it.valueOf(variable) }, rangoSeguroDe(variable, state.sensorNode?.limites ?: LimitesAlerta.POR_DEFECTO))
    }

    private fun goTo(target: Class<*>) {
        startActivity(Intent(this, target))
        finish() // así las flechas no apilan pantallas
    }

    private fun render(state: DevicesUiState) {
        ultimoEstado = state
        val sensor = state.sensorNode
        val reading = sensor?.reading
        val status = sensor?.statusOf(variable) ?: SensorStatus.OFFLINE

        findViewById<TextView>(R.id.tvTituloSensor).text = variable.label
        findViewById<TextView>(R.id.tvNombreSensor).text = sensor?.name ?: "Sin dispositivo"
        findViewById<TextView>(R.id.tvUbicacionEstado).text =
            "${sensor?.location ?: "--"} · ${statusLabel(status)}"
        val palabraGas = textoGas(variable, status, reading)
        val gasSinSenal = palabraGas == "Sin señal"
        findViewById<TextView>(R.id.tvValor).text = when {
            gasSinSenal -> "--"
            palabraGas == "Aire limpio" -> "Sin gas"
            else -> formatValue(variable, reading)
        }

        // Un sensor desconectado conserva su última lectura, pero no se presenta como actual.
        findViewById<TextView>(R.id.tvUltimaLectura).text = when {
            reading == null -> "Sin lecturas disponibles"
            status == SensorStatus.OFFLINE ->
                "Última lectura: ${formatTime(reading.measuredAtMillis)} · " +
                    timeAgo(reading.measuredAtMillis, System.currentTimeMillis()) + " (no es actual)"
            else ->
                "Última lectura: ${formatTime(reading.measuredAtMillis)} · " +
                    timeAgo(reading.measuredAtMillis, System.currentTimeMillis())
        }

        // Insignia de estado: el texto dice lo mismo que el color.
        findViewById<TextView>(R.id.tvConexion).text = palabraGas ?: badgeLabel(status)
        findViewById<CardView>(R.id.cardConexion).setCardBackgroundColor(
            ContextCompat.getColor(this, if (gasSinSenal) R.color.ph_borde else when (status) {
                SensorStatus.NORMAL -> R.color.ph_normal
                SensorStatus.WARNING -> R.color.ph_aviso
                SensorStatus.ALERT -> R.color.ph_alerta
                SensorStatus.OFFLINE -> R.color.ph_borde
            })
        )

        // La variación se calcula con las dos últimas lecturas; sin conexión no se muestra.
        findViewById<TextView>(R.id.tvVariacion).text =
            if (status == SensorStatus.OFFLINE) "--" else formatVariation(variable, state.previousReading, reading)

        findViewById<TextView>(R.id.tvUbicacion).text = sensor?.location ?: "--"
        mostrarResumenLecturas(state)
        findViewById<TextView>(R.id.tvEstado).text = statusLabel(status)
        findViewById<TextView>(R.id.tvRango).text = formatLimit(variable, sensor?.limites ?: LimitesAlerta.POR_DEFECTO)

        // Las recomendaciones solo se muestran con una alerta activa: si siempre están a la vista,
        // con el uso se vuelven ruido y nadie las lee cuando importan.
        findViewById<android.view.View>(R.id.cardRecomendaciones).visibility =
            if (status == SensorStatus.ALERT) android.view.View.VISIBLE else android.view.View.GONE

        // Solo se comparte una lectura que sea actual.
        textoParaCompartir = if (reading != null && status != SensorStatus.OFFLINE) {
            "PulseHome · ${variable.label}: ${formatValue(variable, reading)} " +
                "(${sensor?.location ?: "--"}, ${statusLabel(status).lowercase()}) · " +
                formatTime(reading.measuredAtMillis)
        } else {
            null
        }
    }
}
