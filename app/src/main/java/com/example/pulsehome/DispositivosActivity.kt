package com.example.pulsehome

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.data.FakeDeviceRepository
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.TipoDispositivo
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

// Lista de dispositivos: los tres del sistema (estado en vivo) y los que el usuario agregó.
class DispositivosActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_dispositivos)
        setupBottomNav()

        // El tercer dispositivo es este mismo celular.
        findViewById<TextView>(R.id.tvNombreDispositivo3).text = nombreDelCelular()
        // La descripción del celular depende del uso que se le dio al registrarse.
        findViewById<TextView>(R.id.tvUbicacionDispositivo3).text =
            if (ajustes.config.value.rol == com.example.pulsehome.model.Rol.NODO_SENSOR) "Hace de sensor de la casa (simulado)" else "Celular del familiar que vigila"

        // Los tres dispositivos del sistema abren su detalle.
        abrirDetalleAlTocar(R.id.cardDispositivo1, FakeDeviceRepository.SENSOR_NODE_ID)
        abrirDetalleAlTocar(R.id.cardDispositivo2, FakeDeviceRepository.CENTRAL_NODE_ID)
        abrirDetalleAlTocar(R.id.cardDispositivo3, FakeDeviceRepository.PHONE_ID)

        findViewById<android.view.View>(R.id.btnAgregarDispositivo).setOnClickListener {
            startActivity(Intent(this, AgregarDispositivoActivity::class.java))
        }
        findViewById<android.view.View>(R.id.btnEliminarDispositivo).setOnClickListener {
            confirmarEliminacion()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { mostrarEstados(it) }
            }
        }
    }

    // Al volver de "Agregar dispositivo" se refresca la lista.
    override fun onResume() {
        super.onResume()
        mostrarPropios()
    }

    private fun abrirDetalleAlTocar(cardId: Int, idDispositivo: String) {
        findViewById<android.view.View>(cardId).setOnClickListener {
            startActivity(DetalleDispositivoActivity.crearIntent(this, idDispositivo))
        }
    }

    // El texto "En línea" / "Sin conexión" de cada tarjeta sigue el estado real.
    private fun mostrarEstados(estado: DevicesUiState) {
        mostrarConexionSistema(estado)
        val ids = listOf(
            FakeDeviceRepository.SENSOR_NODE_ID to R.id.tvEstadoDispositivo1,
            FakeDeviceRepository.CENTRAL_NODE_ID to R.id.tvEstadoDispositivo2,
            FakeDeviceRepository.PHONE_ID to R.id.tvEstadoDispositivo3
        )
        for ((id, vistaId) in ids) {
            val enLinea = estado.devices.firstOrNull { it.id == id }?.connection == ConnectionStatus.CONNECTED
            findViewById<TextView>(vistaId).apply {
                text = if (enLinea) "En línea" else "Sin conexión"
                setTextColor(
                    ContextCompat.getColor(
                        this@DispositivosActivity,
                        if (enLinea) R.color.ph_normal_texto else R.color.ph_alerta_texto
                    )
                )
            }
        }
    }

    private fun mostrarPropios() {
        val contenedor = findViewById<LinearLayout>(R.id.contenedorPropios)
        contenedor.removeAllViews()
        val inflador = LayoutInflater.from(this)
        for (d in ajustes.dispositivosPropios()) {
            val fila = inflador.inflate(R.layout.item_dispositivo_propio, contenedor, false)
            fila.findViewById<TextView>(R.id.tvNombreDispositivo).text = d.nombre
            fila.findViewById<TextView>(R.id.tvDetalleDispositivo).text = "${d.tipo.etiqueta} · ${d.ubicacion}"
            fila.findViewById<TextView>(R.id.tvEstadoDispositivo).apply {
                text = "Sin conexión"
                setTextColor(ContextCompat.getColor(this@DispositivosActivity, R.color.ph_texto_secundario))
            }
            fila.setOnClickListener { startActivity(DetalleDispositivoActivity.crearIntent(this, d.id)) }
            contenedor.addView(fila)
        }
    }

    // Solo se pueden eliminar los dispositivos que agregó el usuario.
    private fun confirmarEliminacion() {
        val propios = ajustes.dispositivosPropios()
        if (propios.isEmpty()) {
            Toast.makeText(
                this,
                "No hay dispositivos agregados. Los tres dispositivos del sistema no se pueden eliminar.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val nombres = propios.map { "${it.nombre} (${it.tipo.etiqueta})" }.toTypedArray()
        var elegido = 0
        MaterialAlertDialogBuilder(this)
            .setTitle("Eliminar dispositivo")
            .setSingleChoiceItems(nombres, 0) { _, posicion -> elegido = posicion }
            .setPositiveButton("Eliminar") { _, _ ->
                val dispositivo = propios[elegido]
                ajustes.eliminarDispositivo(dispositivo.id)
                mostrarPropios()
                Toast.makeText(this, "\"${dispositivo.nombre}\" eliminado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
