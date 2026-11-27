package cl.inacap.cultivonpkflowercaresp32

data class Lectura(
    val humedad: Double,
    val temp: Int,
    val luz: Int,
    val ec: Int,
) {
    fun mensaje(): String = "$humedad,$temp,$luz,$ec"

    companion object {
        fun leer(s: String): Lectura {
            val parts = s.split(",")
            require(parts.size >= 4) { "Trama inválida" }
            return Lectura(
                humedad = parts[0].trim().toDouble(),
                temp = parts[1].trim().toInt(),
                luz = parts[2].trim().toInt(),
                ec = parts[3].trim().toInt(),
            )
        }
    }
}
