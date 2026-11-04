package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.example.pulsehome.model.iniciales

// Elegir el color del avatar. No pide permisos de cámara ni de archivos.
class FotoPerfilActivity : AppCompatActivity() {

    private var elegido = 0
    private val circulos = mutableListOf<CardView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_foto_perfil)

        elegido = ajustes.colorAvatar.coerceIn(0, ColoresAvatar.lista.size - 1)
        findViewById<TextView>(R.id.tvIniciales).text = iniciales(ajustes.nombreUsuario)

        val contenedor = findViewById<LinearLayout>(R.id.contenedorColores)
        val tamano = (48 * resources.displayMetrics.density).toInt()
        val margen = (6 * resources.displayMetrics.density).toInt()
        ColoresAvatar.lista.forEachIndexed { posicion, color ->
            val circulo = CardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(tamano, tamano).apply { setMargins(margen, 0, margen, 0) }
                radius = tamano / 2f
                cardElevation = 0f
                setCardBackgroundColor(color)
                contentDescription = "Color ${posicion + 1}"
                setOnClickListener {
                    elegido = posicion
                    pintar()
                }
            }
            circulos.add(circulo)
            contenedor.addView(circulo)
        }
        pintar()

        findViewById<View>(R.id.btnGuardar).setOnClickListener {
            ajustes.colorAvatar = elegido
            mostrarMensaje(R.id.tvMensaje, "Avatar guardado", esError = false)
        }
    }

    // El círculo elegido se ve con un borde de elevación; la vista previa toma su color.
    private fun pintar() {
        findViewById<CardView>(R.id.cardPreview).setCardBackgroundColor(ColoresAvatar.lista[elegido])
        circulos.forEachIndexed { i, c -> c.cardElevation = if (i == elegido) 12f else 0f; c.alpha = if (i == elegido) 1f else 0.55f }
    }
}
