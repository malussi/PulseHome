package com.example.pulsehome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import androidx.core.content.ContextCompat
import com.example.pulsehome.ui.viewModel.RangoSeguro
import com.example.pulsehome.ui.viewModel.calcularGrafico

// Gráfico de línea con las últimas lecturas de una variable. Solo se mira: no tiene botones ni gestos.
// La franja verde es la zona segura y los puntos rojos son lecturas fuera de ella.
class GraficoLecturas(contexto: Context) : View(contexto) {

    private var valores: List<Double> = emptyList()
    private var rango = RangoSeguro(null, null)
    private val densidad = resources.displayMetrics.density

    private val pincelFranja = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(contexto, R.color.ph_normal)
        alpha = 70
    }
    private val pincelLinea = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(contexto, R.color.ph_primario_claro)
        style = Paint.Style.STROKE
        strokeWidth = 2 * densidad
    }
    private val pincelPunto = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pincelTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(contexto, R.color.ph_texto_secundario)
        textSize = 11 * densidad
    }

    // Cambia los datos y vuelve a dibujar.
    fun actualizar(nuevosValores: List<Double>, nuevoRango: RangoSeguro) {
        valores = nuevosValores
        rango = nuevoRango
        contentDescription = "Gráfico de las últimas ${valores.size} lecturas"
        invalidate()
    }

    override fun onMeasure(anchoSpec: Int, altoSpec: Int) {
        val alto = (140 * densidad).toInt()
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, anchoSpec), resolveSize(alto, altoSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val margen = 8 * densidad
        val ancho = width - 2 * margen
        val alto = height - 2 * margen
        if (valores.size < 2) {
            canvas.drawText("Reuniendo lecturas…", margen, height / 2f, pincelTexto)
            return
        }
        val datos = calcularGrafico(valores, rango, ancho, alto)

        canvas.save()
        canvas.translate(margen, margen)
        datos.yZonaSegura?.let {
            canvas.drawRect(0f, it.start, ancho, it.endInclusive, pincelFranja)
        }
        val camino = Path()
        datos.puntos.forEachIndexed { i, p ->
            if (i == 0) camino.moveTo(p.x, p.y) else camino.lineTo(p.x, p.y)
        }
        canvas.drawPath(camino, pincelLinea)
        datos.puntos.forEach { p ->
            pincelPunto.color = ContextCompat.getColor(
                context, if (p.fuera) R.color.ph_alerta_texto else R.color.ph_primario_claro
            )
            canvas.drawCircle(p.x, p.y, 3.5f * densidad, pincelPunto)
        }
        canvas.restore()

        // Valores de los bordes, para saber de qué escala se trata.
        canvas.drawText(String.format("%.0f", datos.escalaMaxima), margen, margen + pincelTexto.textSize, pincelTexto)
        canvas.drawText(String.format("%.0f", datos.escalaMinima), margen, height - margen, pincelTexto)
    }
}
