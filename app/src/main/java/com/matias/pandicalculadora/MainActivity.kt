package com.matias.pandicalculadora

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private lateinit var datos: Datos
    private lateinit var raiz: FrameLayout

    private enum class Pestana { RECETAS, INGREDIENTES }
    private var pestana = Pestana.RECETAS
    private var recetaAbierta: Receta? = null
    private var filtro = ""

    private val MARRON = Color.parseColor("#8D5524")
    private val MARRON_OSCURO = Color.parseColor("#6B3E16")
    private val CREMA = Color.parseColor("#FBF3E6")
    private val GRIS = Color.parseColor("#666666")
    private val ROJO = Color.parseColor("#C62828")
    private val VERDE = Color.parseColor("#2E7D32")

    private val exportar = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(datos.aJson().toString(1).toByteArray()) }
            aviso("Copia guardada.")
        } catch (e: Exception) { aviso("No se pudo guardar la copia.") }
    }

    private val importar = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val texto = contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            val j = JSONObject(texto)
            j.getJSONArray("ingredientes"); j.getJSONArray("recetas")
            AlertDialog.Builder(this)
                .setTitle("Cargar copia")
                .setMessage("Se van a reemplazar todas las recetas e ingredientes actuales por los de la copia. ¿Seguir?")
                .setPositiveButton("Reemplazar") { _, _ ->
                    datos.desdeJson(j); datos.guardar(); mostrarLista(); aviso("Copia cargada.")
                }
                .setNegativeButton("Cancelar", null).show()
        } catch (e: Exception) { aviso("Ese archivo no es una copia de Pandi Calculadora.") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        datos = Datos.cargar(this)
        raiz = FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(MARRON_OSCURO) }
        setContentView(raiz)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (recetaAbierta != null) cerrarReceta() else finish()
            }
        })
        mostrarLista()
        revisarActualizacion()
    }

    override fun onPause() {
        super.onPause()
        datos.guardar()
    }

    // ---------------------------------------------------------------- ayudas de diseño

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun texto(s: CharSequence, tam: Float = 17f, negrita: Boolean = false, color: Int = Color.BLACK) =
        TextView(this).apply {
            text = s; textSize = tam; setTextColor(color)
            if (negrita) setTypeface(typeface, Typeface.BOLD)
        }

    private fun boton(s: String, primario: Boolean = true, al: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 16f
        background = fondo(if (primario) MARRON else CREMA, 10, if (primario) 0 else MARRON)
        setTextColor(if (primario) Color.WHITE else MARRON_OSCURO)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        setOnClickListener { al() }
    }

    private fun fondo(color: Int, radio: Int, borde: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radio).toFloat()
        if (borde != 0) setStroke(dp(1), borde)
    }

    private fun columna(pad: Int = 16) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    private fun fila() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun margen(v: View, arriba: Int = 8): View {
        v.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(arriba) }
        return v
    }

    private fun tarjeta(): LinearLayout = columna(14).apply {
        background = fondo(CREMA, 12)
        isClickable = true; isFocusable = true
    }

    private fun campoTexto(pista: String, valor: String = "") = EditText(this).apply {
        hint = pista; setText(valor); textSize = 17f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        isSingleLine = true
    }

    private fun campoNumero(pista: String, valor: Double) = EditText(this).apply {
        hint = pista; setText(Fmt.edicion(valor)); textSize = 17f
        keyListener = DigitsKeyListener.getInstance("0123456789.,")
        setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        isSingleLine = true
        setSelectAllOnFocus(true)
    }

    private fun etiquetado(etiqueta: String, campo: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(texto(etiqueta, 14f, color = GRIS))
        addView(campo)
    }

    private fun alCambiar(e: EditText, f: (String) -> Unit) = e.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) = f(s.toString())
    })

    private fun aviso(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun spinner(opciones: List<String>, elegido: Int) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opciones)
        setSelection(elegido.coerceAtLeast(0))
    }

    private fun encabezado(titulo: String, volver: (() -> Unit)? = null): View = fila().apply {
        setBackgroundColor(MARRON)
        setPadding(dp(8), dp(12), dp(16), dp(12))
        if (volver != null) addView(Button(this@MainActivity).apply {
            text = "←"; textSize = 22f; setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT); contentDescription = "Volver"
            setOnClickListener { volver() }
        }, LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(texto(titulo, 21f, true, Color.WHITE).apply { setPadding(dp(8), 0, 0, 0) })
    }

    // ---------------------------------------------------------------- pantalla principal

    private fun mostrarLista() {
        recetaAbierta = null
        raiz.removeAllViews()
        val todo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
        todo.addView(encabezado("Pandi Calculadora"))

        val pestanas = fila().apply { setPadding(dp(12), dp(10), dp(12), dp(4)) }
        for ((p, nombre) in listOf(Pestana.RECETAS to "Recetas", Pestana.INGREDIENTES to "Ingredientes")) {
            val b = boton(nombre, primario = p == pestana) { pestana = p; filtro = ""; mostrarLista() }
            pestanas.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4); marginEnd = dp(4)
            })
        }
        todo.addView(pestanas)

        val lista = columna(12)
        val scroll = ScrollView(this).apply { addView(lista) }
        todo.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val abajo = columna(12)
        if (pestana == Pestana.RECETAS) {
            llenarRecetas(lista)
            abajo.addView(boton("+ Nueva receta") { nuevaReceta() })
        } else {
            llenarIngredientes(lista)
            abajo.addView(boton("+ Nuevo ingrediente") { dialogoIngrediente(null) { mostrarLista() } })
        }
        todo.addView(abajo)
        raiz.addView(todo)
    }

    private fun llenarRecetas(lista: LinearLayout) {
        if (datos.recetas.isEmpty()) {
            lista.addView(texto(
                "Todavía no hay recetas.\n\nPrimero cargá los precios de tus ingredientes en la pestaña «Ingredientes» " +
                    "(lo que pagás y cuánto trae el paquete). Después creá una receta con «Nueva receta», " +
                    "agregale los ingredientes con la cantidad que usás y cuántas unidades rinde. " +
                    "La app calcula el costo de cada unidad y el precio de venta sugerido.\n\n" +
                    "Cuando cambie un precio, actualizalo en «Ingredientes» y todas las recetas se recalculan solas.",
                16f, color = GRIS))
        }
        for (r in datos.recetas.sortedBy { it.nombre.lowercase() }) {
            val c = datos.calcular(r)
            val t = tarjeta()
            t.addView(texto(r.nombre.ifBlank { "(sin nombre)" }, 19f, true))
            if (r.rinde > 0) {
                t.addView(texto("Costo: ${Fmt.plata(c.porUnidad)} por ${unidadSingular(r)}", 16f))
                t.addView(texto("Precio sugerido: ${Fmt.plata(c.sugerido)}", 16f, true, MARRON_OSCURO))
            } else {
                t.addView(texto("Costo de toda la receta: ${Fmt.plata(c.total)}", 16f))
                t.addView(texto("⚠ Falta poner cuánto rinde", 14f, color = ROJO))
            }
            if (c.faltanPrecios.isNotEmpty())
                t.addView(texto("⚠ Falta el precio de: ${c.faltanPrecios.distinct().joinToString()}", 14f, color = ROJO))
            t.setOnClickListener { abrirReceta(r) }
            lista.addView(margen(t))
        }
        agregarPie(lista)
    }

    private fun llenarIngredientes(lista: LinearLayout) {
        val buscar = campoTexto("Buscar ingrediente", filtro)
        lista.addView(buscar)
        val cont = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lista.addView(cont)
        fun pintar() {
            cont.removeAllViews()
            val sinPrecio = datos.ingredientes.count { it.precioBase() == null }
            if (sinPrecio > 0 && filtro.isBlank())
                cont.addView(margen(texto("Hay $sinPrecio ingredientes sin precio. Tocá uno para cargarlo.", 15f, color = ROJO)))
            val q = filtro.trim().lowercase()
            for (ing in datos.ingredientes.filter { q.isEmpty() || it.nombre.lowercase().contains(q) }
                .sortedBy { it.nombre.lowercase() }) {
                val t = tarjeta()
                t.addView(texto(ing.nombre, 18f, true))
                if (ing.precioBase() == null) {
                    t.addView(texto("Sin precio · tocá para cargarlo", 15f, color = ROJO))
                } else {
                    t.addView(texto("${Fmt.plata(ing.precio)} por ${Fmt.numero(ing.cantidad)} ${etiquetaUnidad(ing.unidad, ing.cantidad)}", 15f))
                    t.addView(texto("Sale ${ing.precioReferencia()}", 15f, color = GRIS))
                }
                t.setOnClickListener { dialogoIngrediente(ing) { mostrarLista() } }
                cont.addView(margen(t))
            }
        }
        alCambiar(buscar) { filtro = it; pintar() }
        pintar()
        agregarPie(lista)
    }

    private fun agregarPie(lista: LinearLayout) {
        val pie = columna(0)
        pie.addView(margen(texto("Copia de seguridad", 15f, true, GRIS), 28))
        pie.addView(margen(texto("Guardá una copia de tus recetas y precios (por ejemplo en Drive o mandatela por WhatsApp) " +
            "para no perderlos si cambiás de teléfono.", 14f, color = GRIS), 2))
        val f = fila()
        f.addView(boton("Guardar copia", false) { exportar.launch("pandi-calculadora.json") },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        f.addView(boton("Cargar copia", false) { importar.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) })
        pie.addView(margen(f))
        pie.addView(margen(texto("Versión ${Updater.nombreActual(this)}", 13f, color = GRIS), 20))
        if (!Updater.puedeInstalar(this))
            pie.addView(margen(boton("Permitir actualizaciones automáticas", false) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }))
        pie.addView(margen(boton("Buscar actualización", false) { buscarActualizacion() }))
        lista.addView(pie)
    }

    private fun etiquetaUnidad(u: Unidad, cant: Double) = when {
        cant == 1.0 -> u.etiqueta
        u == Unidad.U -> "unidades"
        u == Unidad.DOC -> "docenas"
        u == Unidad.L -> "litros"
        else -> u.etiqueta
    }

    private fun unidadSingular(r: Receta): String {
        val u = r.unidadRinde.trim().lowercase()
        return when {
            u.isEmpty() || u == "unidades" -> "unidad"
            u == "docenas" -> "docena"
            u == "porciones" -> "porción"
            u.endsWith("es") && u.length > 4 -> u.dropLast(2)
            u.endsWith("s") -> u.dropLast(1)
            else -> u
        }
    }

    // ---------------------------------------------------------------- ingredientes

    /** Alta o edición de un ingrediente. [listo] recibe el ingrediente guardado (o null si se borró). */
    private fun dialogoIngrediente(ing: Ingrediente?, nombreInicial: String = "", listo: (Ingrediente?) -> Unit) {
        val col = columna(20)
        val nombre = campoTexto("Ej.: Harina 0000", ing?.nombre ?: nombreInicial)
        col.addView(etiquetado("Nombre", nombre))
        col.addView(margen(texto("¿Cómo lo comprás?", 15f, true), 14))
        val f = fila()
        val cant = campoNumero("Cantidad", ing?.cantidad ?: 1.0)
        val unidades = Unidad.entries
        val sp = spinner(unidades.map { it.etiqueta }, unidades.indexOf(ing?.unidad ?: Unidad.KG))
        f.addView(etiquetado("Trae", cant), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        f.addView(sp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
        col.addView(f)
        val precio = campoNumero("Ej.: 20000", ing?.precio ?: 0.0)
        col.addView(margen(etiquetado("Precio que pagás ($)", precio)))
        val ref = texto("", 15f, color = MARRON_OSCURO)
        col.addView(margen(ref))
        col.addView(margen(texto("Ejemplo: bolsa de 25 kg a \$ 20.000 → Trae 25 kg, precio 20000.", 13f, color = GRIS)))

        fun actualizar() {
            val prueba = Ingrediente(0, "", Fmt.leer(cant.text.toString()) ?: 0.0, unidades[sp.selectedItemPosition],
                Fmt.leer(precio.text.toString()) ?: 0.0)
            ref.text = prueba.precioReferencia()?.let { "Sale $it" } ?: ""
        }
        alCambiar(cant) { actualizar() }; alCambiar(precio) { actualizar() }
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = actualizar()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        actualizar()

        val usado = ing?.let { datos.recetasQueUsan(it.id) } ?: emptyList()
        val b = AlertDialog.Builder(this)
            .setTitle(if (ing == null) "Nuevo ingrediente" else "Editar ingrediente")
            .setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar", null)
        if (ing != null) b.setNeutralButton("Borrar", null)
        val d = b.create().apply { setCanceledOnTouchOutside(false) }
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = nombre.text.toString().trim()
                val c = Fmt.leer(cant.text.toString()) ?: 0.0
                val p = Fmt.leer(precio.text.toString()) ?: 0.0
                val u = unidades[sp.selectedItemPosition]
                when {
                    n.isEmpty() -> nombre.error = "Poné un nombre"
                    c <= 0 -> cant.error = "¿Cuánto trae?"
                    ing != null && u.base != ing.unidad.base && usado.isNotEmpty() ->
                        aviso("No se puede pasar de ${ing.unidad.base} a ${u.base} porque ya se usa en recetas.")
                    else -> {
                        val res = ing ?: Ingrediente(datos.nuevoId(), n, c, u, p).also { datos.ingredientes += it }
                        res.nombre = n; res.cantidad = c; res.unidad = u; res.precio = p
                        datos.guardar(); d.dismiss(); listo(res)
                    }
                }
            }
            d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                val msg = if (usado.isEmpty()) "¿Borrar «${ing!!.nombre}»?"
                else "«${ing!!.nombre}» se usa en: ${usado.joinToString { it.nombre }}. Si lo borrás, se saca de esas recetas. ¿Borrar igual?"
                AlertDialog.Builder(this).setMessage(msg)
                    .setPositiveButton("Borrar") { _, _ ->
                        datos.ingredientes.remove(ing)
                        datos.recetas.forEach { r -> r.items.removeAll { it.ingredienteId == ing.id } }
                        datos.guardar(); d.dismiss(); listo(null)
                    }
                    .setNegativeButton("Cancelar", null).show()
            }
        }
        d.show()
    }

    // ---------------------------------------------------------------- recetas

    private fun nuevaReceta() {
        val nombre = campoTexto("Ej.: Medialunas de manteca")
        val col = columna(20).apply { addView(nombre) }
        val d = AlertDialog.Builder(this).setTitle("Nueva receta").setView(col)
            .setPositiveButton("Crear", null).setNegativeButton("Cancelar", null).create().apply { setCanceledOnTouchOutside(false) }
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = nombre.text.toString().trim()
                if (n.isEmpty()) { nombre.error = "Poné un nombre"; return@setOnClickListener }
                val r = Receta(datos.nuevoId(), n)
                datos.recetas += r; datos.guardar(); d.dismiss(); abrirReceta(r)
            }
        }
        d.show()
        nombre.requestFocus()
    }

    private fun cerrarReceta() {
        datos.guardar()
        mostrarLista()
    }

    private lateinit var resumen: LinearLayout
    private lateinit var listaItems: LinearLayout
    private lateinit var listaGastos: LinearLayout

    private fun abrirReceta(r: Receta) {
        recetaAbierta = r
        raiz.removeAllViews()
        val todo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
        todo.addView(encabezado(r.nombre) { cerrarReceta() })
        val col = columna(16)
        todo.addView(ScrollView(this).apply { addView(col) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val nombre = campoTexto("Nombre", r.nombre)
        alCambiar(nombre) { r.nombre = it.trim() }
        col.addView(etiquetado("Nombre de la receta", nombre))

        val f = fila()
        val rinde = campoNumero("Ej.: 24", r.rinde)
        val uRinde = campoTexto("unidades", r.unidadRinde)
        f.addView(etiquetado("¿Cuánto rinde?", rinde), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        f.addView(etiquetado("", uRinde), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        alCambiar(rinde) { r.rinde = Fmt.leer(it) ?: 0.0; refrescar(r) }
        alCambiar(uRinde) { r.unidadRinde = it.trim(); refrescar(r) }
        col.addView(margen(f, 12))
        col.addView(texto("Ej.: 24 unidades, 2 kg, 12 porciones, 1 torta.", 13f, color = GRIS))

        col.addView(margen(texto("Ingredientes", 19f, true, MARRON_OSCURO), 24))
        listaItems = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listaItems)
        col.addView(margen(boton("+ Agregar ingrediente", false) { dialogoItem(r, null) }, 10))

        col.addView(margen(texto("Otros costos", 19f, true, MARRON_OSCURO), 24))
        val pct = campoNumero("0", r.gastosPct)
        alCambiar(pct) { r.gastosPct = Fmt.leer(it) ?: 0.0; refrescar(r) }
        col.addView(margen(etiquetado("Gastos generales (luz, gas, alquiler…) en % sobre los ingredientes", pct)))
        col.addView(margen(texto("Gastos fijos de esta receta (envases, bolsas, mano de obra…):", 14f, color = GRIS), 10))
        listaGastos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listaGastos)
        col.addView(margen(boton("+ Agregar gasto", false) { dialogoGasto(r, null) }, 10))

        col.addView(margen(texto("Precio", 19f, true, MARRON_OSCURO), 24))
        val margenCampo = campoNumero("100", r.margenPct)
        alCambiar(margenCampo) { r.margenPct = Fmt.leer(it) ?: 0.0; refrescar(r) }
        col.addView(margen(etiquetado("Ganancia que querés (%) sobre el costo", margenCampo)))
        val venta = campoNumero("Opcional", r.precioVenta)
        alCambiar(venta) { r.precioVenta = Fmt.leer(it) ?: 0.0; refrescar(r) }
        col.addView(margen(etiquetado("Precio al que lo vendés hoy, por ${unidadSingular(r)} (opcional)", venta)))

        resumen = tarjeta().apply { isClickable = false }
        col.addView(margen(resumen, 20))

        val acciones = fila()
        acciones.addView(boton("Compartir", false) { compartir(r) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        acciones.addView(boton("Duplicar", false) { duplicar(r) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
        acciones.addView(boton("Borrar", false) { borrarReceta(r) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        col.addView(margen(acciones, 16))

        raiz.addView(todo)
        pintarItems(r)
        pintarGastos(r)
        refrescar(r)
    }

    private fun pintarItems(r: Receta) {
        listaItems.removeAllViews()
        if (r.items.isEmpty()) listaItems.addView(texto("Sin ingredientes todavía.", 15f, color = GRIS))
        for (it in r.items) {
            val ing = datos.ingrediente(it.ingredienteId)
            val t = tarjeta()
            val f = fila()
            val izq = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            izq.addView(texto(ing?.nombre ?: "?", 17f, true))
            izq.addView(texto("${Fmt.numero(it.cantidad)} ${etiquetaUnidad(it.unidad, it.cantidad)}", 15f, color = GRIS))
            f.addView(izq, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val costo = datos.costoItem(it)
            f.addView(if (costo == null) texto("sin precio", 15f, color = ROJO) else texto(Fmt.plata(costo), 16f))
            t.addView(f)
            t.setOnClickListener { _ -> dialogoItem(r, it) }
            listaItems.addView(margen(t, 6))
        }
    }

    private fun pintarGastos(r: Receta) {
        listaGastos.removeAllViews()
        for (g in r.otrosGastos) {
            val t = tarjeta()
            val f = fila()
            f.addView(texto(g.nombre, 16f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            f.addView(texto(Fmt.plata(g.monto), 16f))
            t.addView(f)
            t.setOnClickListener { dialogoGasto(r, g) }
            listaGastos.addView(margen(t, 6))
        }
    }

    private fun refrescar(r: Receta) {
        if (!::resumen.isInitialized) return
        val c = datos.calcular(r)
        resumen.removeAllViews()
        fun renglon(a: String, b: String, negrita: Boolean = false, color: Int = Color.BLACK, tam: Float = 16f) {
            val f = fila()
            f.addView(texto(a, tam, negrita, color), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            f.addView(texto(b, tam, negrita, color))
            resumen.addView(margen(f, 4))
        }
        resumen.addView(texto("Resultado", 18f, true, MARRON_OSCURO))
        renglon("Ingredientes", Fmt.plata(c.ingredientes))
        if (r.gastosPct != 0.0) renglon("Gastos generales (${Fmt.numero(r.gastosPct)}%)", Fmt.plata(c.gastosGenerales))
        if (r.otrosGastos.isNotEmpty()) renglon("Gastos fijos", Fmt.plata(c.otros))
        renglon("Costo total de la receta", Fmt.plata(c.total), true)
        val un = unidadSingular(r)
        if (r.rinde > 0) {
            renglon("Rinde ${Fmt.numero(r.rinde)} ${r.unidadRinde.ifBlank { "unidades" }}", "")
            renglon("Costo por $un", Fmt.plata(c.porUnidad), true)
            renglon("Precio sugerido (+${Fmt.numero(r.margenPct)}%)", Fmt.plata(c.sugerido), true, MARRON_OSCURO, 18f)
        }
        if (r.precioVenta > 0 && r.rinde > 0) {
            val gana = r.precioVenta - c.porUnidad
            val pctReal = if (c.porUnidad > 0) gana / c.porUnidad * 100 else 0.0
            renglon(
                if (gana >= 0) "A ${Fmt.plata(r.precioVenta)} ganás por $un" else "A ${Fmt.plata(r.precioVenta)} perdés por $un",
                "${Fmt.plata(kotlin.math.abs(gana))} (${Fmt.numero(Math.round(pctReal).toDouble())}%)",
                true, if (gana >= 0) VERDE else ROJO)
        }
        if (r.rinde <= 0) resumen.addView(margen(texto("⚠ Poné cuánto rinde la receta para ver el costo por unidad y el precio sugerido.", 14f, color = ROJO)))
        if (c.faltanPrecios.isNotEmpty())
            resumen.addView(margen(texto("⚠ No está contado: ${c.faltanPrecios.distinct().joinToString()} (falta el precio).", 14f, color = ROJO)))
    }

    /** Agregar o cambiar un ingrediente dentro de la receta. */
    private fun dialogoItem(r: Receta, item: Item?, preelegido: Long? = null) {
        val ings = datos.ingredientes.sortedBy { it.nombre.lowercase() }
        val col = columna(20)
        val opciones = ings.map { it.nombre } + "+ Ingrediente nuevo…"
        val elegidoId = preelegido ?: item?.ingredienteId
        val sp = spinner(opciones, ings.indexOfFirst { it.id == elegidoId }.let { if (it < 0) 0 else it })
        col.addView(etiquetado("Ingrediente", sp))
        val f = fila()
        val cant = campoNumero("Cantidad", item?.cantidad ?: 0.0)
        val spU = Spinner(this)
        f.addView(etiquetado("Cantidad que usás", cant), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        f.addView(spU, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(margen(f, 12))
        val costo = texto("", 16f, true, MARRON_OSCURO)
        col.addView(margen(costo, 12))

        var unidades = listOf<Unidad>()
        fun ingElegido() = ings.getOrNull(sp.selectedItemPosition)
        fun calcularCosto() {
            val ing = ingElegido() ?: run { costo.text = ""; return }
            val u = unidades.getOrNull(spU.selectedItemPosition) ?: return
            val c = Fmt.leer(cant.text.toString()) ?: 0.0
            val pb = ing.precioBase()
            costo.text = if (pb == null) "Este ingrediente no tiene precio cargado." else "Cuesta ${Fmt.plata(c * u.factor * pb)}"
        }
        fun cargarUnidades() {
            val ing = ingElegido() ?: return
            unidades = ing.unidad.compatibles()
            // Para usar, lo más cómodo suele ser la unidad chica (g, ml, unidad)
            val pref = item?.takeIf { it.ingredienteId == ing.id }?.unidad
                ?: unidades.first { it.factor == 1.0 }
            spU.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, unidades.map { it.etiqueta })
            spU.setSelection(unidades.indexOf(pref).coerceAtLeast(0))
            calcularCosto()
        }

        val b = AlertDialog.Builder(this)
            .setTitle(if (item == null) "Agregar ingrediente" else "Cambiar ingrediente")
            .setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null)
        if (item != null) b.setNeutralButton("Quitar", null)
        val d = b.create().apply { setCanceledOnTouchOutside(false) }

        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos == ings.size) {   // "Ingrediente nuevo"
                    d.dismiss()
                    dialogoIngrediente(null) { nuevo ->
                        if (nuevo != null) dialogoItem(r, item, nuevo.id) else dialogoItem(r, item)
                    }
                    return
                }
                cargarUnidades()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spU.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = calcularCosto()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        alCambiar(cant) { calcularCosto() }
        cargarUnidades()

        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val ing = ingElegido() ?: return@setOnClickListener
                val c = Fmt.leer(cant.text.toString()) ?: 0.0
                if (c <= 0) { cant.error = "¿Cuánto usás?"; return@setOnClickListener }
                val u = unidades.getOrNull(spU.selectedItemPosition) ?: ing.unidad
                if (item == null) r.items += Item(ing.id, c, u)
                else { item.ingredienteId = ing.id; item.cantidad = c; item.unidad = u }
                datos.guardar(); d.dismiss(); pintarItems(r); refrescar(r)
            }
            d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                r.items.remove(item); datos.guardar(); d.dismiss(); pintarItems(r); refrescar(r)
            }
        }
        d.show()
    }

    private fun dialogoGasto(r: Receta, g: Gasto?) {
        val col = columna(20)
        val nombre = campoTexto("Ej.: Bandejas y bolsas", g?.nombre ?: "")
        val monto = campoNumero("Ej.: 1500", g?.monto ?: 0.0)
        col.addView(etiquetado("Qué es", nombre))
        col.addView(margen(etiquetado("Cuánto cuesta para toda la receta ($)", monto), 12))
        val b = AlertDialog.Builder(this).setTitle(if (g == null) "Agregar gasto" else "Cambiar gasto")
            .setView(col).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null)
        if (g != null) b.setNeutralButton("Quitar", null)
        val d = b.create().apply { setCanceledOnTouchOutside(false) }
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = nombre.text.toString().trim()
                val m = Fmt.leer(monto.text.toString()) ?: 0.0
                if (n.isEmpty()) { nombre.error = "Poné qué es"; return@setOnClickListener }
                if (g == null) r.otrosGastos += Gasto(n, m) else { g.nombre = n; g.monto = m }
                datos.guardar(); d.dismiss(); pintarGastos(r); refrescar(r)
            }
            d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                r.otrosGastos.remove(g); datos.guardar(); d.dismiss(); pintarGastos(r); refrescar(r)
            }
        }
        d.show()
    }

    private fun duplicar(r: Receta) {
        val copia = Receta(datos.nuevoId(), r.nombre + " (copia)", r.rinde, r.unidadRinde,
            r.items.map { Item(it.ingredienteId, it.cantidad, it.unidad) }.toMutableList(),
            r.gastosPct, r.otrosGastos.map { Gasto(it.nombre, it.monto) }.toMutableList(), r.margenPct, r.precioVenta)
        datos.recetas += copia; datos.guardar()
        abrirReceta(copia)
        aviso("Receta duplicada. Cambiale el nombre y lo que haga falta.")
    }

    private fun borrarReceta(r: Receta) {
        AlertDialog.Builder(this).setMessage("¿Borrar la receta «${r.nombre}»?")
            .setPositiveButton("Borrar") { _, _ -> datos.recetas.remove(r); datos.guardar(); mostrarLista() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun compartir(r: Receta) {
        val c = datos.calcular(r)
        val un = unidadSingular(r)
        val sb = StringBuilder()
        sb.appendLine("*${r.nombre}*")
        sb.appendLine("Rinde ${Fmt.numero(r.rinde)} ${r.unidadRinde.ifBlank { "unidades" }}")
        sb.appendLine()
        for (it in r.items) {
            val ing = datos.ingrediente(it.ingredienteId) ?: continue
            val costo = datos.costoItem(it)
            sb.appendLine("• ${ing.nombre}: ${Fmt.numero(it.cantidad)} ${etiquetaUnidad(it.unidad, it.cantidad)} = ${costo?.let { Fmt.plata(it) } ?: "sin precio"}")
        }
        for (g in r.otrosGastos) sb.appendLine("• ${g.nombre}: ${Fmt.plata(g.monto)}")
        if (r.gastosPct != 0.0) sb.appendLine("• Gastos generales ${Fmt.numero(r.gastosPct)}%: ${Fmt.plata(c.gastosGenerales)}")
        sb.appendLine()
        sb.appendLine("Costo total: ${Fmt.plata(c.total)}")
        sb.appendLine("Costo por $un: ${Fmt.plata(c.porUnidad)}")
        sb.appendLine("Precio sugerido (+${Fmt.numero(r.margenPct)}%): ${Fmt.plata(c.sugerido)}")
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sb.toString().trim()),
            "Compartir receta"))
    }

    // ---------------------------------------------------------------- actualizaciones

    private fun revisarActualizacion() {
        Thread {
            val v = Updater.revisionRapida(this) ?: return@Thread
            runOnUiThread {
                AlertDialog.Builder(this).setTitle("Versión nueva")
                    .setMessage("Hay una versión nueva de Pandi Calculadora (${v.nombre}). ¿Instalarla ahora?")
                    .setPositiveButton("Instalar") { _, _ -> instalar(v) }
                    .setNegativeButton("Después", null).show()
            }
        }.start()
    }

    private fun buscarActualizacion() {
        aviso("Buscando…")
        Thread {
            val (msg, v) = Updater.revisarAhora(this)
            runOnUiThread { aviso(msg); if (v != null) instalar(v) }
        }.start()
    }

    private fun instalar(v: Updater.Version) {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        Thread {
            try { Updater.instalar(this, v) }
            catch (e: Exception) { runOnUiThread { aviso("No se pudo bajar la actualización.") } }
        }.start()
    }
}
