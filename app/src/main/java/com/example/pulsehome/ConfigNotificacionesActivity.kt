package com.example.pulsehome

import android.os.Bundle
import android.widget.CompoundButton
import androidx.appcompat.app.AppCompatActivity
import com.example.pulsehome.model.PoliticaAvisos
import com.example.pulsehome.model.PrefsNotificacion
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.etiquetaEspera
import com.google.android.material.materialswitch.MaterialSwitch

// Elegir de qué variables se muestran alertas. Los cambios se guardan al mover cada interruptor
// y se aplican en Historial, Notificaciones y Resumen semanal.
class ConfigNotificacionesActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_config_notificaciones)

        val temperatura = findViewById<MaterialSwitch>(R.id.swTemperatura)
        val humedad = findViewById<MaterialSwitch>(R.id.swHumedad)
        val gas = findViewById<MaterialSwitch>(R.id.swGas)

        val actuales = ajustes.prefsNotificacion
        temperatura.isChecked = actuales.temperatura
        humedad.isChecked = actuales.humedad
        gas.isChecked = actuales.gas

        // Se asignan después de poner los valores iniciales para no guardar en vano.
        val guardar = CompoundButton.OnCheckedChangeListener { _, _ ->
            ajustes.prefsNotificacion = PrefsNotificacion(
                temperatura = temperatura.isChecked,
                humedad = humedad.isChecked,
                gas = gas.isChecked
            )
        }
        agregarSeccionCuandoAvisar()

        temperatura.setOnCheckedChangeListener(guardar)
        humedad.setOnCheckedChangeListener(guardar)
        gas.setOnCheckedChangeListener(guardar)
    }

    // Sección "Cuándo avisar": por cada variable se elige cuánto tiempo seguido debe estar fuera de
    // rango antes de mandar la notificación. La alerta dentro de la app aparece siempre al instante.
    // Se arma por código, justo antes del texto de estado al final de la pantalla.
    private fun agregarSeccionCuandoAvisar() {
        val referencia = findViewById<android.widget.TextView>(R.id.tvEstadoPrefs)
        val padre = referencia.parent as? android.widget.LinearLayout ?: return
        val posicion = padre.indexOfChild(referencia)
        val dp = resources.displayMetrics.density

        fun texto(contenido: String, tamano: Float, color: Int, negrita: Boolean = false) =
            android.widget.TextView(this).apply {
                text = contenido
                textSize = tamano
                setTextColor(androidx.core.content.ContextCompat.getColor(this@ConfigNotificacionesActivity, color))
                if (negrita) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

        val titulo = texto("Cuándo avisar", 16f, R.color.ph_texto, negrita = true)
            .apply { setPadding(0, (8 * dp).toInt(), 0, 0) }
        val ayuda = texto(
            "Tiempo que la variable debe seguir fuera de rango antes de enviar la notificación. " +
                "La alerta dentro de la app aparece siempre al instante. " +
                "Una temperatura de ${PoliticaAvisos.TEMPERATURA_CRITICA.toInt()} °C o más avisa de inmediato.",
            12f, R.color.ph_texto_secundario
        )
        padre.addView(titulo, posicion)
        padre.addView(ayuda, posicion + 1)

        var lugar = posicion + 2
        // Las tres variables y, al final, el nodo sensor sin conexión (clave null).
        val filas = buildList<SensorVariable?> {
            addAll(SensorVariable.entries)
            add(null)
        }
        for (variable in filas) {
            val nombre = variable?.label ?: "Sensor de la casa sin conexión"
            fun leer() = if (variable == null) ajustes.tiempoAvisoNodo() else ajustes.tiempoAviso(variable)
            fun guardar(ms: Long) {
                if (variable == null) ajustes.guardarTiempoAvisoNodo(ms) else ajustes.guardarTiempoAviso(variable, ms)
            }
            val fila = texto("", 14f, R.color.ph_primario_claro).apply {
                minHeight = (48 * dp).toInt()
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            fun actualizar() {
                fila.text = "$nombre: avisar ${etiquetaEspera(leer()).lowercase()}"
            }
            actualizar()
            fila.setOnClickListener {
                // Si el valor actual no está en la lista (por ejemplo el predeterminado del modo simulado), se agrega.
                val opciones = (PoliticaAvisos.OPCIONES_MS + leer()).distinct().sorted()
                val etiquetas = opciones.map { etiquetaEspera(it) }.toTypedArray()
                val actual = opciones.indexOf(leer()).coerceAtLeast(0)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("$nombre: avisar tras")
                    .setSingleChoiceItems(etiquetas, actual) { dialogo, posicionElegida ->
                        guardar(opciones[posicionElegida])
                        actualizar()
                        dialogo.dismiss()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            padre.addView(fila, lugar++)
        }
    }
}
