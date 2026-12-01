package com.example.pulsehome

import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.data.DeviceAlreadyExistsException
import com.example.pulsehome.data.DevicePermissionException
import com.example.pulsehome.data.FirebaseDeviceRepository
import com.example.pulsehome.data.conexionBase
import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.Zona
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

// Agrega un Arduino nuevo (por ejemplo en otra habitación). Guarda sus datos estáticos en Firestore
// (ID, nombre y habitación) y deja en la Realtime Database su zona y sus límites de alerta.
// La app no crea lecturas: el Arduino las escribe en la Realtime Database con ese mismo ID,
// y recién ahí el dispositivo pasa a "En línea".
// Cada dispositivo trae los tres sensores (temperatura, humedad y gas); si el Arduino aún no
// manda una variable, la app muestra "--" y si no manda nada, "Sin conexión".
class AgregarDispositivoActivity : AppCompatActivity() {

    // Si el celular está conectado a internet. Sin conexión, Firestore guarda el dispositivo
    // en el celular y lo envía solo al volver la red.
    private var enLinea = true

    // Zona y límites de alerta del dispositivo nuevo.
    private lateinit var editor: EditorLimites

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_agregar_dispositivo)

        // Zona y límites: parte con lo recomendado para la última zona usada (o Centro) y la estación actual.
        editor = EditorLimites(this)
        findViewById<android.widget.LinearLayout>(R.id.contenedorLimites).addView(editor.vista)
        editor.alCambiar = {
            findViewById<android.widget.Button>(R.id.btnGuardarDispositivo).text = "Agregar dispositivo"
        }
        val zonaInicial = Zona.deClave(app.ajustes.zonaPreferida) ?: Zona.CENTRO
        editor.cargar(zonaInicial, LimitesAlerta.POR_DEFECTO)
        editor.usarRecomendado()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                conexionBase(app.baseDeDatos).collect { conectado ->
                    enLinea = conectado
                    findViewById<TextView>(R.id.tvEstadoRed).apply {
                        text = if (conectado) "● Celular con internet"
                        else "● Celular sin internet · lo que agregues se enviará al volver la conexión"
                        setTextColor(
                            ContextCompat.getColor(
                                this@AgregarDispositivoActivity,
                                if (conectado) R.color.ph_normal_texto else R.color.ph_atencion
                            )
                        )
                    }
                }
            }
        }

        findViewById<android.view.View>(R.id.btnGuardarDispositivo).setOnClickListener { guardar() }
    }

    private fun guardar() {
        val uid = app.cuenta.uidActual ?: return mostrarMensaje(R.id.tvMensaje, "Inicia sesión primero.", true)
        val repo = FirebaseDeviceRepository(FirebaseFirestore.getInstance(), app.baseDeDatos, uid)
        val id = findViewById<EditText>(R.id.etIdDispositivo).text.toString()
        val nombre = findViewById<EditText>(R.id.etNombreDispositivo).text.toString()
        val ubicacion = findViewById<EditText>(R.id.etUbicacionDispositivo).text.toString()
        // Lo imposible se bloquea. Lo raro se advierte y se guarda al tocar otra vez.
        val limites = editor.revisarParaGuardar()
        if (limites == null) {
            if (editor.advertenciasMostradas) {
                findViewById<android.widget.Button>(R.id.btnGuardarDispositivo).text = "Agregar de todos modos"
            }
            return
        }
        lifecycleScope.launch {
            try {
                val enviado = repo.addDevice(id, nombre, ubicacion, enLinea, editor.zona(), limites)
                app.ajustes.zonaPreferida = editor.zona().clave
                // Listo: se avisa con un mensaje corto y se vuelve a la pantalla anterior.
                android.widget.Toast.makeText(
                    this@AgregarDispositivoActivity,
                    if (enviado) "Dispositivo agregado"
                    else "Sin conexión: se enviará solo al volver internet",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                finish()
            } catch (e: IllegalArgumentException) {
                mostrarMensaje(R.id.tvMensaje, e.message ?: "Datos no válidos.", true)
            } catch (e: DeviceAlreadyExistsException) {
                mostrarMensaje(R.id.tvMensaje, "Ya existe un dispositivo con ese ID. Usa otro.", true)
            } catch (e: DevicePermissionException) {
                mostrarMensaje(R.id.tvMensaje, "Las reglas de Firestore rechazaron el dispositivo. Revisa que estén publicadas.", true)
            } catch (e: Exception) {
                mostrarMensaje(R.id.tvMensaje, "No se pudo agregar: ${e.message}", true)
            }
        }
    }
}
