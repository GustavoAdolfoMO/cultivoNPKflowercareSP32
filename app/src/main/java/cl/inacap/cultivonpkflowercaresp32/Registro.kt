package cl.inacap.cultivonpkflowercaresp32

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class Registro(context: Context) : SQLiteOpenHelper(context, "cultivo.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE usuarios (" +
                    "usuario TEXT PRIMARY KEY, " +
                    "clave TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE lecturas (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "usuario TEXT NOT NULL, " +
                    "modo TEXT NOT NULL, " +
                    "humedad REAL NOT NULL, " +
                    "temp INTEGER NOT NULL, " +
                    "luz INTEGER NOT NULL, " +
                    "ec INTEGER NOT NULL, " +
                    "fecha TEXT DEFAULT CURRENT_TIMESTAMP)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS lecturas")
        db.execSQL("DROP TABLE IF EXISTS usuarios")
        onCreate(db)
    }

    fun acceso(usuario: String, clave: String, crear: Boolean): Boolean {
        val db = writableDatabase
        if (crear) {
            val cursor = db.rawQuery("SELECT 1 FROM usuarios WHERE usuario = ?", arrayOf(usuario))
            val exists = cursor.moveToFirst()
            cursor.close()
            if (exists) return false
            val values = ContentValues().apply {
                put("usuario", usuario)
                put("clave", clave)
            }
            val rowId = db.insert("usuarios", null, values)
            return rowId != -1L
        } else {
            val cursor = db.rawQuery("SELECT clave FROM usuarios WHERE usuario = ?", arrayOf(usuario))
            if (!cursor.moveToFirst()) {
                cursor.close()
                return false
            }
            val storedClave = cursor.getString(0)
            cursor.close()
            return storedClave == clave
        }
    }

    fun guardar(usuario: String, modo: String, lectura: Lectura) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("usuario", usuario)
            put("modo", modo)
            put("humedad", lectura.humedad)
            put("temp", lectura.temp)
            put("luz", lectura.luz)
            put("ec", lectura.ec)
        }
        db.insert("lecturas", null, values)
    }

    fun ultimas(usuario: String): List<String> {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT modo, humedad, temp, luz, ec, fecha FROM lecturas WHERE usuario = ? ORDER BY id DESC LIMIT 20",
            arrayOf(usuario)
        )
        val lista = mutableListOf<String>()
        while (cursor.moveToNext()) {
            val modo = cursor.getString(0)
            val humedad = cursor.getDouble(1)
            val temp = cursor.getInt(2)
            val luz = cursor.getInt(3)
            val ec = cursor.getInt(4)
            val fecha = cursor.getString(5) ?: ""
            lista.add("[$fecha] $modo\nHum: $humedad% | Temp: $temp°C | Luz: $luz lx | EC: $ec µS/cm")
        }
        cursor.close()
        return lista
    }
}
