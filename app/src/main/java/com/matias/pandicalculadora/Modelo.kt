package com.matias.pandicalculadora

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Unidades de compra y de uso. Las que comparten "base" se pueden convertir entre sí. */
enum class Unidad(val etiqueta: String, val base: String, val factor: Double) {
    KG("kg", "g", 1000.0),
    G("g", "g", 1.0),
    L("litro", "ml", 1000.0),
    ML("ml", "ml", 1.0),
    U("unidad", "u", 1.0),
    DOC("docena", "u", 12.0);

    fun compatibles() = entries.filter { it.base == base }

    companion object {
        fun de(nombre: String?) = entries.firstOrNull { it.name == nombre } ?: KG
    }
}

/** Materia prima tal como se compra: "Harina 0000, bolsa de 25 kg, $ 20.000". */
class Ingrediente(
    var id: Long,
    var nombre: String,
    var cantidad: Double,
    var unidad: Unidad,
    var precio: Double,
) {
    /** Precio por gramo, mililitro o unidad. null si falta el precio. */
    fun precioBase(): Double? =
        if (precio > 0 && cantidad > 0) precio / (cantidad * unidad.factor) else null

    /** "$ 800 el kg", para mostrar cuánto sale en la unidad grande. */
    fun precioReferencia(): String? {
        val pb = precioBase() ?: return null
        val ref = when (unidad.base) { "g" -> Unidad.KG; "ml" -> Unidad.L; else -> Unidad.U }
        return "${Fmt.plata(pb * ref.factor)} el ${ref.etiqueta}"
    }
}

class Item(var ingredienteId: Long, var cantidad: Double, var unidad: Unidad)

class Gasto(var nombre: String, var monto: Double)

class Receta(
    var id: Long,
    var nombre: String,
    var rinde: Double = 1.0,
    var unidadRinde: String = "unidades",
    val items: MutableList<Item> = mutableListOf(),
    var gastosPct: Double = 0.0,
    val otrosGastos: MutableList<Gasto> = mutableListOf(),
    var margenPct: Double = 100.0,
    var precioVenta: Double = 0.0,
)

/** Resultado de calcular una receta con los precios actuales. */
class Calculo(
    val ingredientes: Double,
    val gastosGenerales: Double,
    val otros: Double,
    val faltanPrecios: List<String>,
    val rinde: Double,
    val margenPct: Double,
) {
    val total get() = ingredientes + gastosGenerales + otros
    val porUnidad get() = if (rinde > 0) total / rinde else total
    val sugerido get() = porUnidad * (1 + margenPct / 100)
}

/** Todos los datos de la app, guardados en un archivo JSON. */
class Datos(private val archivo: File) {
    val ingredientes = mutableListOf<Ingrediente>()
    val recetas = mutableListOf<Receta>()
    private var proximoId = 1L

    fun nuevoId() = proximoId++

    fun ingrediente(id: Long) = ingredientes.firstOrNull { it.id == id }

    fun costoItem(it: Item): Double? {
        val ing = ingrediente(it.ingredienteId) ?: return null
        val pb = ing.precioBase() ?: return null
        return it.cantidad * it.unidad.factor * pb
    }

    fun calcular(r: Receta): Calculo {
        var suma = 0.0
        val faltan = mutableListOf<String>()
        for (it in r.items) {
            val c = costoItem(it)
            if (c == null) faltan += ingrediente(it.ingredienteId)?.nombre ?: "?"
            else suma += c
        }
        return Calculo(
            ingredientes = suma,
            gastosGenerales = suma * r.gastosPct / 100,
            otros = r.otrosGastos.sumOf { it.monto },
            faltanPrecios = faltan,
            rinde = r.rinde,
            margenPct = r.margenPct,
        )
    }

    fun recetasQueUsan(ingId: Long) = recetas.filter { r -> r.items.any { it.ingredienteId == ingId } }

    fun guardar() {
        val tmp = File(archivo.path + ".tmp")
        tmp.writeText(aJson().toString(1))
        tmp.renameTo(archivo)
    }

    fun aJson(): JSONObject = JSONObject().apply {
        put("version", 1)
        put("proximoId", proximoId)
        put("ingredientes", JSONArray().apply {
            ingredientes.forEach {
                put(JSONObject().put("id", it.id).put("nombre", it.nombre).put("cantidad", it.cantidad)
                    .put("unidad", it.unidad.name).put("precio", it.precio))
            }
        })
        put("recetas", JSONArray().apply {
            recetas.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id); put("nombre", r.nombre); put("rinde", r.rinde)
                    put("unidadRinde", r.unidadRinde); put("gastosPct", r.gastosPct)
                    put("margenPct", r.margenPct); put("precioVenta", r.precioVenta)
                    put("items", JSONArray().apply {
                        r.items.forEach {
                            put(JSONObject().put("ing", it.ingredienteId).put("cantidad", it.cantidad).put("unidad", it.unidad.name))
                        }
                    })
                    put("otros", JSONArray().apply {
                        r.otrosGastos.forEach { put(JSONObject().put("nombre", it.nombre).put("monto", it.monto)) }
                    })
                })
            }
        })
    }

    /** Reemplaza todo con el contenido de un JSON (archivo propio o copia de seguridad). */
    fun desdeJson(j: JSONObject) {
        val ings = mutableListOf<Ingrediente>()
        val recs = mutableListOf<Receta>()
        j.getJSONArray("ingredientes").let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                ings += Ingrediente(o.getLong("id"), o.getString("nombre"), o.getDouble("cantidad"),
                    Unidad.de(o.optString("unidad")), o.optDouble("precio", 0.0))
            }
        }
        j.getJSONArray("recetas").let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val r = Receta(o.getLong("id"), o.getString("nombre"), o.optDouble("rinde", 1.0),
                    o.optString("unidadRinde", "unidades"), gastosPct = o.optDouble("gastosPct", 0.0),
                    margenPct = o.optDouble("margenPct", 100.0), precioVenta = o.optDouble("precioVenta", 0.0))
                o.optJSONArray("items")?.let { its ->
                    for (k in 0 until its.length()) {
                        val x = its.getJSONObject(k)
                        r.items += Item(x.getLong("ing"), x.getDouble("cantidad"), Unidad.de(x.optString("unidad")))
                    }
                }
                o.optJSONArray("otros")?.let { os ->
                    for (k in 0 until os.length()) {
                        val x = os.getJSONObject(k)
                        r.otrosGastos += Gasto(x.getString("nombre"), x.getDouble("monto"))
                    }
                }
                recs += r
            }
        }
        ingredientes.clear(); ingredientes += ings
        recetas.clear(); recetas += recs
        val maxId = (ings.map { it.id } + recs.map { it.id }).maxOrNull() ?: 0
        proximoId = maxOf(j.optLong("proximoId", 1), maxId + 1)
    }

    companion object {
        fun cargar(ctx: Context): Datos {
            val d = Datos(File(ctx.filesDir, "datos.json"))
            val f = d.archivo
            if (f.exists()) {
                try { d.desdeJson(JSONObject(f.readText())); return d } catch (_: Exception) {}
            }
            d.cargarIniciales()
            d.guardar()
            return d
        }
    }

    /**
     * Datos iniciales: los ingredientes, precios y recetas de la planilla de Pandi
     * ("El estanque café"). Lo que la planilla no decía queda sin precio o sin cantidad.
     */
    private fun cargarIniciales() {
        fun ing(n: String, c: Double, u: Unidad, precio: Double = 0.0) =
            Ingrediente(nuevoId(), n, c, u, precio).also { ingredientes += it }
        val harinaLeudante = ing("Harina leudante", 1.0, Unidad.KG, 1500.0)
        val harina000 = ing("Harina 000", 1.0, Unidad.KG)
        val harina0000 = ing("Harina 0000", 1.0, Unidad.KG)
        val manteca = ing("Manteca", 200.0, Unidad.G, 3750.0)
        val huevos = ing("Huevos", 6.0, Unidad.U, 2190.0)
        val azucar = ing("Azúcar", 1.0, Unidad.KG, 1400.0)
        val ricota = ing("Ricota", 500.0, Unidad.G, 3000.0)
        val crema = ing("Crema de leche", 200.0, Unidad.ML, 2090.0)
        val maicena = ing("Maicena", 500.0, Unidad.G, 3550.0)
        val ddl = ing("Dulce de leche repostero", 400.0, Unidad.G, 2990.0)
        val coco = ing("Coco rallado", 100.0, Unidad.G, 6000.0)
        val vainilla = ing("Esencia de vainilla", 100.0, Unidad.ML)
        val levadura = ing("Levadura fresca", 50.0, Unidad.G)
        val jamon = ing("Jamón", 1.0, Unidad.KG)
        val chocolate = ing("Chocolate semiamargo", 1.0, Unidad.KG)
        val leche = ing("Leche", 1.0, Unidad.L)
        val polvo = ing("Polvo de hornear", 100.0, Unidad.G)
        val limon = ing("Limón", 1.0, Unidad.U)
        ing("Sal", 1.0, Unidad.KG); ing("Aceite", 1.0, Unidad.L)

        fun receta(n: String, rinde: Double, unidad: String, venta: Double, vararg items: Triple<Ingrediente, Double, Unidad>) {
            recetas += Receta(nuevoId(), n, rinde, unidad, precioVenta = venta,
                items = items.map { Item(it.first.id, it.second, it.third) }.toMutableList())
        }
        fun t(i: Ingrediente, c: Double, u: Unidad) = Triple(i, c, u)
        val g = Unidad.G; val ml = Unidad.ML; val u = Unidad.U
        receta("Tarta de ricota", 1.0, "tarta", 36000.0,
            t(harinaLeudante, 400.0, g), t(manteca, 200.0, g), t(huevos, 4.0, u), t(azucar, 250.0, g),
            t(ricota, 500.0, g), t(crema, 100.0, ml), t(maicena, 60.0, g), t(ddl, 200.0, g),
            t(vainilla, 5.0, ml), t(limon, 1.0, u))
        receta("Coquitos", 0.0, "unidades", 900.0,
            t(coco, 100.0, g), t(azucar, 125.0, g), t(huevos, 2.0, u), t(vainilla, 5.0, ml))
        receta("Pancitos saborizados de jamón y cebolla", 15.0, "unidades", 0.0,
            t(harina000, 1000.0, g), t(levadura, 50.0, g), t(jamon, 250.0, g))
        receta("Brownies", 0.0, "unidades", 0.0,
            t(chocolate, 200.0, g), t(manteca, 150.0, g), t(azucar, 200.0, g), t(huevos, 3.0, u),
            t(harina0000, 120.0, g), t(vainilla, 5.0, ml))
        receta("Lemon pie (relleno)", 1.0, "tarta", 0.0,
            t(huevos, 4.0, u), t(azucar, 200.0, g), t(leche, 500.0, ml), t(maicena, 60.0, g),
            t(manteca, 50.0, g), t(limon, 3.0, u))
        receta("Muffins de limón", 0.0, "unidades", 0.0,
            t(harina0000, 250.0, g), t(azucar, 150.0, g), t(huevos, 2.0, u), t(manteca, 120.0, g),
            t(leche, 120.0, ml), t(polvo, 12.0, g), t(limon, 1.0, u), t(vainilla, 5.0, ml))
    }
}

/** Formatos argentinos: "$ 1.234,50", "2,5". */
object Fmt {
    private val sim = DecimalFormatSymbols(Locale("es", "AR"))
    private val plata = DecimalFormat("#,##0.00", sim)
    private val numero = DecimalFormat("#,##0.###", sim)
    private val edicion = DecimalFormat("0.###", sim)

    fun plata(x: Double) = "$ " + plata.format(x)
    fun numero(x: Double): String = numero.format(x)
    /** Para poner en un campo de texto (sin separador de miles). */
    fun edicion(x: Double): String = if (x == 0.0) "" else edicion.format(x)

    /**
     * Lee lo que escribió la persona: "2,5", "2.5", "1.500" (mil quinientos), "1.500,50".
     * Un punto seguido de grupos de 3 cifras se toma como separador de miles.
     */
    fun leer(s: String): Double? {
        var t = s.trim().replace("$", "").replace(" ", "")
        if (t.isEmpty()) return null
        t = when {
            t.contains(',') -> t.replace(".", "").replace(',', '.')
            Regex("[1-9]\\d{0,2}(\\.\\d{3})+").matches(t) -> t.replace(".", "")
            else -> t
        }
        return t.toDoubleOrNull()
    }
}
