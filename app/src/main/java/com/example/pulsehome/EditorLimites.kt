package com.example.pulsehome

import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.pulsehome.model.Estacion
import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.Zona
import com.example.pulsehome.model.formatoNumero
import com.example.pulsehome.model.recomendados
import com.example.pulsehome.model.resumenDeLimites
import com.example.pulsehome.model.validarLimites

// Medidas y estilos que usan las pantallas armadas por código.
fun AppCompatActivity.dpPx(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

fun AppCompatActivity.fondoRedondeado(colorRes: Int, radioDp: Int): GradientDrawable =
    GradientDrawable().apply {
        setColor(ContextCompat.getColor(this@fondoRedondeado, colorRes))
        cornerRadius = dpPx(radioDp).toFloat()
    }

// Botón de texto con el mismo estilo que los chips de Inicio.
fun AppCompatActivity.botonPh(texto: String, colorRes: Int = R.color.ph_primario, alTocar: () -> Unit): TextView =
    TextView(this).apply {
        text = texto
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(ContextCompat.getColor(this@botonPh, R.color.ph_texto))
        background = fondoRedondeado(colorRes, 12)
        setPadding(dpPx(16), dpPx(12), dpPx(16), dpPx(12))
        // Alto mínimo de 48 dp para que se pueda tocar con comodidad.
        minHeight = dpPx(48)
        setOnClickListener { alTocar() }
    }

// Editor de zona y límites de alerta de un dispositivo. Se usa al agregar un dispositivo y en el
// Panel de control. Por defecto muestra solo lo recomendado para la zona y la estación del año.
// "Personalizar" abre los números para editarlos. Lo imposible se bloquea y lo raro se advierte.
class EditorLimites(private val actividad: AppCompatActivity) {

    val vista: LinearLayout = LinearLayout(actividad).apply { orientation = LinearLayout.VERTICAL }

    private var zona: Zona = Zona.CENTRO
    private val estacion: Estacion =
        Estacion.deMes(java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1)

    private val campos = LinkedHashMap<String, EditText>()
    private val filaZonas = LinearLayout(actividad).apply { orientation = LinearLayout.HORIZONTAL }
    private val tvRecomendado = TextView(actividad)
    private val tvResumen = TextView(actividad)
    private val tvMensaje = TextView(actividad)
    private val panelCampos = LinearLayout(actividad).apply { orientation = LinearLayout.VERTICAL }
    private var rellenando = false
    private lateinit var botonPersonalizar: TextView
    private lateinit var botonRecomendado: TextView

    // true después de mostrar advertencias: el siguiente intento de guardar las acepta.
    var advertenciasMostradas = false
        private set

    // Se llama cada vez que la persona cambia algo (para que la pantalla restablezca su botón Guardar).
    var alCambiar: () -> Unit = {}

    init {
        val colorSecundario = ContextCompat.getColor(actividad, R.color.ph_texto_secundario)
        val colorTexto = ContextCompat.getColor(actividad, R.color.ph_texto)

        tvRecomendado.apply {
            textSize = 14f
            setTextColor(colorTexto)
        }
        vista.addView(tvRecomendado)

        filaZonas.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = actividad.dpPx(8) }
        vista.addView(filaZonas)

        tvResumen.apply {
            textSize = 12f
            setTextColor(colorSecundario)
            setPadding(0, actividad.dpPx(8), 0, 0)
        }
        vista.addView(tvResumen)

        val botones = LinearLayout(actividad).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, actividad.dpPx(8), 0, 0)
        }
        botonRecomendado = actividad.botonPh("Usar recomendado") {
            panelCampos.visibility = View.GONE
            usarRecomendado()
        }
        botones.addView(botonRecomendado)
        val separador = View(actividad).apply { layoutParams = LinearLayout.LayoutParams(actividad.dpPx(8), 1) }
        botones.addView(separador)
        botonPersonalizar = actividad.botonPh("Personalizar", R.color.ph_superficie_alta) {
            panelCampos.visibility = if (panelCampos.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            pintarBotones()
        }
        botones.addView(botonPersonalizar)
        vista.addView(botones)

        panelCampos.visibility = View.GONE
        agregarGrupo("Temperatura (°C)", listOf(
            "tempAvisoMin" to "Aviso si baja de", "tempAvisoMax" to "Aviso si sube de",
            "tempAlertaMin" to "Alerta si baja de", "tempAlertaMax" to "Alerta si sube de"
        ))
        agregarGrupo("Humedad (%)", listOf(
            "humAvisoMin" to "Aviso si baja de", "humAvisoMax" to "Aviso si sube de",
            "humAlertaMin" to "Alerta si baja de", "humAlertaMax" to "Alerta si sube de"
        ))
        agregarGrupo("Gas (% del límite de explosión)", listOf("gas" to "Alerta desde"))
        vista.addView(panelCampos)

        tvMensaje.apply {
            textSize = 14f
            setPadding(0, actividad.dpPx(8), 0, 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        vista.addView(tvMensaje)

        dibujarZonas()
    }

    private fun agregarGrupo(titulo: String, filas: List<Pair<String, String>>) {
        panelCampos.addView(TextView(actividad).apply {
            text = titulo
            textSize = 14f
            setTextColor(ContextCompat.getColor(actividad, R.color.ph_texto))
            setPadding(0, actividad.dpPx(12), 0, actividad.dpPx(4))
        })
        for ((clave, etiqueta) in filas) {
            val fila = LinearLayout(actividad).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, actividad.dpPx(4), 0, actividad.dpPx(4))
            }
            fila.addView(TextView(actividad).apply {
                text = etiqueta
                textSize = 14f
                setTextColor(ContextCompat.getColor(actividad, R.color.ph_texto_secundario))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val campo = EditText(actividad).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                textSize = 16f
                gravity = Gravity.END
                setTextColor(ContextCompat.getColor(actividad, R.color.ph_texto))
                background = actividad.fondoRedondeado(R.color.ph_superficie_alta, 8)
                setPadding(actividad.dpPx(12), actividad.dpPx(8), actividad.dpPx(12), actividad.dpPx(8))
                minHeight = actividad.dpPx(48)
                layoutParams = LinearLayout.LayoutParams(actividad.dpPx(96), LinearLayout.LayoutParams.WRAP_CONTENT)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        if (!rellenando) alEditar()
                    }
                })
            }
            campos[clave] = campo
            fila.addView(campo)
            panelCampos.addView(fila)
        }
    }

    private fun dibujarZonas() {
        filaZonas.removeAllViews()
        for (z in Zona.entries) {
            val elegida = z == zona
            val chip = TextView(actividad).apply {
                text = z.etiqueta
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(actividad, R.color.ph_texto))
                if (elegida) setTypeface(typeface, android.graphics.Typeface.BOLD)
                background = actividad.fondoRedondeado(if (elegida) R.color.ph_primario else R.color.ph_superficie_alta, 24)
                setPadding(actividad.dpPx(16), actividad.dpPx(8), actividad.dpPx(16), actividad.dpPx(8))
                minHeight = actividad.dpPx(48)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = actividad.dpPx(8) }
                setOnClickListener {
                    zona = z
                    dibujarZonas()
                    usarRecomendado()
                }
            }
            filaZonas.addView(chip)
        }
    }

    fun zona(): Zona = zona

    // Carga los límites de un dispositivo (o los recomendados si todavía no tiene zona).
    fun cargar(zonaInicial: Zona?, limites: LimitesAlerta) {
        zona = zonaInicial ?: zona
        dibujarZonas()
        rellenar(limites)
    }

    // Rellena con lo recomendado para la zona y la estación actuales.
    fun usarRecomendado() = rellenar(recomendados(zona, estacion))

    private fun rellenar(l: LimitesAlerta) {
        rellenando = true
        campos["tempAvisoMin"]?.setText(formatoNumero(l.tempAvisoMin))
        campos["tempAvisoMax"]?.setText(formatoNumero(l.tempAvisoMax))
        campos["tempAlertaMin"]?.setText(formatoNumero(l.tempAlertaMin))
        campos["tempAlertaMax"]?.setText(formatoNumero(l.tempAlertaMax))
        campos["humAvisoMin"]?.setText(formatoNumero(l.humAvisoMin))
        campos["humAvisoMax"]?.setText(formatoNumero(l.humAvisoMax))
        campos["humAlertaMin"]?.setText(formatoNumero(l.humAlertaMin))
        campos["humAlertaMax"]?.setText(formatoNumero(l.humAlertaMax))
        campos["gas"]?.setText(l.gasAlertaPorcentaje.toString())
        rellenando = false
        alEditar()
    }

    // Solo el modo elegido se ve azul. Personalizar queda azul si el panel de números está abierto
    // o si los números ya no son los recomendados. Si no, el azul es de "Usar recomendado".
    private fun pintarBotones() {
        val personalizado = panelCampos.visibility == View.VISIBLE || leer() != recomendados(zona, estacion)
        botonPersonalizar.background =
            actividad.fondoRedondeado(if (personalizado) R.color.ph_primario else R.color.ph_superficie_alta, 12)
        botonRecomendado.background =
            actividad.fondoRedondeado(if (personalizado) R.color.ph_superficie_alta else R.color.ph_primario, 12)
    }

    private fun alEditar() {
        advertenciasMostradas = false
        tvMensaje.text = ""
        val l = leer()
        val esLoRecomendado = l == recomendados(zona, estacion)
        tvRecomendado.text = if (esLoRecomendado) {
            "Recomendado para ${zona.etiqueta} en ${estacion.etiqueta}"
        } else {
            "Límites personalizados (${zona.etiqueta})"
        }
        tvResumen.text = if (l != null) resumenDeLimites(l) else "Revisa que todos los campos sean números."
        // Avisa al instante si un valor es imposible o poco realista, sin esperar a que se toque Guardar.
        if (l != null) {
            val r = validarLimites(l)
            if (!r.valido) {
                mostrar(r.errores.joinToString("\n"), R.color.ph_alerta_texto)
            } else if (r.advertencias.isNotEmpty()) {
                mostrar(r.advertencias.joinToString("\n"), R.color.ph_atencion)
            }
        }
        pintarBotones()
        alCambiar()
    }

    private fun numero(clave: String): Double? =
        campos[clave]?.text?.toString()?.trim()?.replace(',', '.')?.toDoubleOrNull()

    // Los límites escritos, o null si algún campo no es un número.
    fun leer(): LimitesAlerta? {
        val gas = numero("gas")
        if (gas == null || gas % 1.0 != 0.0) return null
        return LimitesAlerta(
            tempAvisoMin = numero("tempAvisoMin") ?: return null,
            tempAvisoMax = numero("tempAvisoMax") ?: return null,
            tempAlertaMin = numero("tempAlertaMin") ?: return null,
            tempAlertaMax = numero("tempAlertaMax") ?: return null,
            humAvisoMin = numero("humAvisoMin") ?: return null,
            humAvisoMax = numero("humAvisoMax") ?: return null,
            humAlertaMin = numero("humAlertaMin") ?: return null,
            humAlertaMax = numero("humAlertaMax") ?: return null,
            gasAlertaPorcentaje = gas.toInt()
        )
    }

    // Revisa los límites. Devuelve los límites listos para guardar, o null si hay un error (se muestra)
    // o si hay advertencias que la persona aún no aceptó (se muestran; al volver a tocar Guardar se aceptan).
    fun revisarParaGuardar(): LimitesAlerta? {
        val l = leer()
        if (l == null) {
            mostrar("Revisa que todos los campos sean números. El gas va sin decimales.", R.color.ph_alerta_texto)
            panelCampos.visibility = View.VISIBLE
            pintarBotones()
            return null
        }
        val r = validarLimites(l)
        if (!r.valido) {
            mostrar(r.errores.joinToString("\n"), R.color.ph_alerta_texto)
            panelCampos.visibility = View.VISIBLE
            pintarBotones()
            return null
        }
        if (r.advertencias.isNotEmpty() && !advertenciasMostradas) {
            mostrar(r.advertencias.joinToString("\n") + "\nToca otra vez para guardar de todos modos.", R.color.ph_atencion)
            advertenciasMostradas = true
            panelCampos.visibility = View.VISIBLE
            pintarBotones()
            return null
        }
        return l
    }

    fun mostrar(texto: String, colorRes: Int) {
        tvMensaje.setTextColor(ContextCompat.getColor(actividad, colorRes))
        tvMensaje.text = texto
    }
}
