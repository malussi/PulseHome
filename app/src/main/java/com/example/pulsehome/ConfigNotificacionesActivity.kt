package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.pulsehome.model.PoliticaAvisos
import com.example.pulsehome.model.PrefsNotificacion
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.etiquetaEspera
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

// Control de notificaciones. Cada variable tiene su interruptor y, justo debajo, cuánto tiempo
// seguido debe estar fuera de rango antes de enviar la notificación. Los cambios se guardan solos
// y se aplican en Historial, Notificaciones y Resumen semanal.
class ConfigNotificacionesActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_config_notificaciones)

        val temperatura = findViewById<MaterialSwitch>(R.id.swTemperatura)
        val humedad = findViewById<MaterialSwitch>(R.id.swHumedad)
        val gas = findViewById<MaterialSwitch>(R.id.swGas)

        val filaTemperatura = findViewById<View>(R.id.filaTemperatura)
        val filaHumedad = findViewById<View>(R.id.filaHumedad)
        val filaGas = findViewById<View>(R.id.filaGas)

        val actuales = ajustes.prefsNotificacion
        temperatura.isChecked = actuales.temperatura
        humedad.isChecked = actuales.humedad
        gas.isChecked = actuales.gas

        // Nota fija con la regla de la temperatura crítica
        findViewById<TextView>(R.id.tvNotaAvisos).text =
            "La alerta dentro de la app aparece siempre al instante. " +
                "Una temperatura de ${PoliticaAvisos.TEMPERATURA_CRITICA.toInt()} °C o más avisa de inmediato."

        // Si el interruptor está apagado, la fila del tiempo se ve apagada y no se puede tocar.
        fun actualizarFilas() {
            marcarFila(filaTemperatura, temperatura.isChecked)
            marcarFila(filaHumedad, humedad.isChecked)
            marcarFila(filaGas, gas.isChecked)
        }
        actualizarFilas()

        // Cada fila abre la lista de tiempos de su variable
        configurarFila(filaTemperatura, R.id.tvTiempoTemperatura, "Temperatura", SensorVariable.TEMPERATURE)
        configurarFila(filaHumedad, R.id.tvTiempoHumedad, "Humedad", SensorVariable.HUMIDITY)
        configurarFila(filaGas, R.id.tvTiempoGas, "Gas", SensorVariable.GAS)
        // La última fila es para el aviso de sensor sin conexión (variable null)
        configurarFila(findViewById(R.id.filaNodo), R.id.tvTiempoNodo, "Sensor sin conexión", null)

        // Se asignan después de poner los valores iniciales para no guardar en vano.
        val guardar = CompoundButton.OnCheckedChangeListener { _, _ ->
            ajustes.prefsNotificacion = PrefsNotificacion(
                temperatura = temperatura.isChecked,
                humedad = humedad.isChecked,
                gas = gas.isChecked
            )
            actualizarFilas()
        }
        temperatura.setOnCheckedChangeListener(guardar)
        humedad.setOnCheckedChangeListener(guardar)
        gas.setOnCheckedChangeListener(guardar)
    }

    private fun marcarFila(fila: View, activa: Boolean) {
        fila.isEnabled = activa
        fila.alpha = if (activa) 1f else 0.4f
    }

    // Deja la fila lista: muestra el tiempo actual y abre una lista para cambiarlo al tocarla.
    private fun configurarFila(fila: View, idTexto: Int, nombre: String, variable: SensorVariable?) {
        val valor = findViewById<TextView>(idTexto)

        fun leer() = if (variable == null) ajustes.tiempoAvisoNodo() else ajustes.tiempoAviso(variable)
        fun guardar(ms: Long) {
            if (variable == null) ajustes.guardarTiempoAvisoNodo(ms) else ajustes.guardarTiempoAviso(variable, ms)
        }
        fun actualizar() {
            valor.text = etiquetaEspera(leer())
        }
        actualizar()

        fila.setOnClickListener {
            // Si el valor actual no está en la lista (por ejemplo uno elegido antes), se agrega.
            val opciones = (PoliticaAvisos.OPCIONES_MS + leer()).distinct().sorted()
            val etiquetas = opciones.map { etiquetaEspera(it) }.toTypedArray()
            val actual = opciones.indexOf(leer()).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle("$nombre: avisar después de")
                .setSingleChoiceItems(etiquetas, actual) { dialogo, posicionElegida ->
                    guardar(opciones[posicionElegida])
                    actualizar()
                    dialogo.dismiss()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }
}
