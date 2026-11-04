package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.pulsehome.model.DispositivoPropio
import com.example.pulsehome.model.TipoDispositivo
import com.example.pulsehome.model.errorNuevoDispositivo
import com.example.pulsehome.model.generarIdDispositivo

// Formulario para registrar un dispositivo nuevo. Se valida antes de guardar.
class AgregarDispositivoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_agregar_dispositivo)

        val nombre = findViewById<EditText>(R.id.etNombre)
        val ubicacion = findViewById<EditText>(R.id.etUbicacion)
        val tipos = findViewById<RadioGroup>(R.id.rgTipo)

        // Si se llegó desde un chip de Inicio (Cocina, Pieza), la ubicación viene escrita.
        intent.getStringExtra(EXTRA_UBICACION)?.let { ubicacion.setText(it) }

        findViewById<View>(R.id.btnGuardar).setOnClickListener {
            val error = errorNuevoDispositivo(
                nombre.text.toString(), ubicacion.text.toString(), ajustes.dispositivosPropios()
            )
            if (error != null) {
                mostrarMensaje(R.id.tvMensaje, error, esError = true)
                return@setOnClickListener
            }
            val tipo = when (tipos.checkedRadioButtonId) {
                R.id.rbActuador -> TipoDispositivo.ACTUADOR
                R.id.rbCelular -> TipoDispositivo.CELULAR
                else -> TipoDispositivo.SENSOR
            }
            ajustes.agregarDispositivo(
                DispositivoPropio(generarIdDispositivo(), tipo, nombre.text.toString().trim(), ubicacion.text.toString().trim())
            )
            finish()
        }
    }

    companion object {
        const val EXTRA_UBICACION = "ubicacion"
    }
}
