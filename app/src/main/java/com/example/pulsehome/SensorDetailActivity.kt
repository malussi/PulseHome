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
import com.example.pulsehome.data.FakeDeviceRepository
import com.example.pulsehome.model.SensorStatus
import com.example.pulsehome.model.SensorVariable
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
import com.example.pulsehome.ui.viewModel.timeAgo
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
                devicesViewModel.uiState.collect { render(it) }
            }
        }
    }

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
            menu.add(0, 2, 1, "Ver sensor de la casa")
            menu.add(0, 3, 2, "Control de notificaciones")
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> startActivity(
                        Intent(this@SensorDetailActivity, HistorialActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                    2 -> startActivity(
                        DetalleDispositivoActivity.crearIntent(
                            this@SensorDetailActivity, FakeDeviceRepository.SENSOR_NODE_ID
                        )
                    )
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
        val referencia = findViewById<TextView>(R.id.tvVariacion)
        val padre = referencia.parent as? android.widget.LinearLayout ?: return
        var vista = padre.findViewWithTag<TextView>("resumenLecturas")
        if (vista == null) {
            vista = TextView(this).apply {
                tag = "resumenLecturas"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@SensorDetailActivity, R.color.ph_texto_secundario))
            }
            padre.addView(vista, padre.indexOfChild(referencia) + 1)
        }
        vista.text = formatResumen(variable, resumenDeLecturas(variable, state.lecturas))
        mostrarGrafico(padre, vista, state)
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
        grafico.actualizar(state.lecturas.map { it.valueOf(variable) }, rangoSeguroDe(variable))
    }

    private fun goTo(target: Class<*>) {
        startActivity(Intent(this, target))
        finish() // así las flechas no apilan pantallas
    }

    private fun render(state: DevicesUiState) {
        val sensor = state.sensorNode
        val reading = sensor?.reading
        val status = sensor?.statusOf(variable) ?: SensorStatus.OFFLINE

        findViewById<TextView>(R.id.tvTituloSensor).text = variable.label
        findViewById<TextView>(R.id.tvNombreSensor).text = sensor?.name ?: "Sin dispositivo"
        findViewById<TextView>(R.id.tvUbicacionEstado).text =
            "${sensor?.location ?: "--"} · ${statusLabel(status)}"
        findViewById<TextView>(R.id.tvValor).text = formatValue(variable, reading)

        // Un sensor desconectado conserva su última lectura, pero no se presenta como actual.
        findViewById<TextView>(R.id.tvUltimaLectura).text = when {
            reading == null -> "Sin lecturas disponibles"
            status == SensorStatus.OFFLINE ->
                "Última lectura guardada (${formatTime(reading.measuredAtMillis)}); no es actual"
            else ->
                "Lectura: ${formatTime(reading.measuredAtMillis)} · " +
                    timeAgo(reading.measuredAtMillis, System.currentTimeMillis())
        }

        // Insignia de estado: el texto dice lo mismo que el color.
        findViewById<TextView>(R.id.tvConexion).text = badgeLabel(status)
        findViewById<CardView>(R.id.cardConexion).setCardBackgroundColor(
            ContextCompat.getColor(this, when (status) {
                SensorStatus.NORMAL -> R.color.ph_normal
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
        findViewById<TextView>(R.id.tvRango).text = formatLimit(variable)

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
