package com.example.pulsehome

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.Rol
import kotlinx.coroutines.launch

// Resumen de solo lectura: quién es el usuario, qué rol tiene y cómo está la conexión.
class EstadoCuentaActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_estado_cuenta)

        val config = ajustes.config.value
        findViewById<TextView>(R.id.tvNombre).text = ajustes.nombreUsuario
        findViewById<TextView>(R.id.tvCorreo).text = ajustes.correoUsuario.ifBlank { "Sin registrar" }
        findViewById<TextView>(R.id.tvRolHogar).text =
            if (config.rol == Rol.NODO_SENSOR) "Mide en la casa (sensor simulado)" else "Vigila la casa (familiar)"
        findViewById<TextView>(R.id.tvCodigoHogar).text = config.codigoHogar
        findViewById<TextView>(R.id.tvVersion).text =
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"

        // La conexión se actualiza en vivo mientras la pantalla está abierta.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                sesion.enLinea.collect { enLinea ->
                    findViewById<TextView>(R.id.tvEstadoRed).apply {
                        text = if (enLinea) "Conectado" else "Sin conexión"
                        setTextColor(
                            ContextCompat.getColor(
                                this@EstadoCuentaActivity,
                                if (enLinea) R.color.ph_normal_texto else R.color.ph_alerta_texto
                            )
                        )
                    }
                }
            }
        }
    }
}
