package com.example.pulsehome.ui.viewModel

import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.SensorVariable

// Cálculos del gráfico de lecturas recientes. Son funciones puras (sin Android) para poder
// probarlas con tests unitarios; la vista GraficoLecturas solo dibuja lo que se calcula aquí.

// Zona segura de cada variable. null significa que ese lado no tiene límite.
data class RangoSeguro(val minimo: Double?, val maximo: Double?)

// La zona segura que se dibuja es el rango cómodo (el de aviso) del dispositivo.
fun rangoSeguroDe(variable: SensorVariable, limites: LimitesAlerta = LimitesAlerta.POR_DEFECTO): RangoSeguro =
    when (variable) {
        SensorVariable.TEMPERATURE -> RangoSeguro(limites.tempAvisoMin, limites.tempAvisoMax)
        SensorVariable.HUMIDITY -> RangoSeguro(limites.humAvisoMin, limites.humAvisoMax)
        SensorVariable.GAS -> RangoSeguro(null, limites.gasAlertaPorcentaje.toDouble())
    }

// Un punto del gráfico ya escalado al tamaño de la vista. "fuera" indica si ese valor
// estaba fuera de la zona segura.
data class PuntoGrafico(val x: Float, val y: Float, val fuera: Boolean)

// Resultado del cálculo: los puntos y los valores que quedaron en el borde de abajo y de arriba.
data class DatosGrafico(
    val puntos: List<PuntoGrafico>,
    val escalaMinima: Double,
    val escalaMaxima: Double,
    val yZonaSegura: ClosedFloatingPointRange<Float>?
)

fun calcularGrafico(
    valores: List<Double>,
    rango: RangoSeguro,
    ancho: Float,
    alto: Float
): DatosGrafico {
    if (valores.isEmpty()) return DatosGrafico(emptyList(), 0.0, 1.0, null)

    // La escala incluye siempre la zona segura, para que se vea dónde está el límite.
    var bajo = minOf(valores.min(), rango.minimo ?: valores.min())
    var alto2 = maxOf(valores.max(), rango.maximo ?: valores.max())
    if (alto2 - bajo < 1e-9) {
        bajo -= 1.0
        alto2 += 1.0
    }
    val margen = (alto2 - bajo) * 0.1
    bajo -= margen
    alto2 += margen

    fun yDe(v: Double): Float = (alto - ((v - bajo) / (alto2 - bajo)).toFloat() * alto)

    val n = valores.size
    val puntos = valores.mapIndexed { i, v ->
        val x = if (n == 1) ancho / 2f else i * ancho / (n - 1)
        val fuera = (rango.minimo != null && v < rango.minimo) || (rango.maximo != null && v > rango.maximo)
        PuntoGrafico(x, yDe(v), fuera)
    }
    // La zona segura va entre el límite de arriba y el de abajo (si falta uno, llega al borde).
    val yArriba = rango.maximo?.let { yDe(it) } ?: 0f
    val yAbajo = rango.minimo?.let { yDe(it) } ?: alto
    return DatosGrafico(puntos, bajo, alto2, yArriba..yAbajo)
}
