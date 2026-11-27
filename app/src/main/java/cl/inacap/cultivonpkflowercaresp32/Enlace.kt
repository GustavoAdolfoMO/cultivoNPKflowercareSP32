package cl.inacap.cultivonpkflowercaresp32

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

@SuppressLint("MissingPermission")
class Enlace(
    private val onStatus: (String, Boolean) -> Unit,
    private val onData: (String) -> Unit
) {
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private var socket: BluetoothSocket? = null
    private var serverSocket: BluetoothServerSocket? = null
    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun iniciar(adaptador: BluetoothAdapter, equipo: BluetoothDevice?, esEsp32: Boolean) {
        parar()
        onStatus("Conectando…", false)
        job = scope.launch {
            try {
                if (equipo != null) {
                    val tmpSocket = if (esEsp32) {
                        equipo.createInsecureRfcommSocketToServiceRecord(sppUuid)
                    } else {
                        equipo.createRfcommSocketToServiceRecord(sppUuid)
                    }
                    adaptador.cancelDiscovery()
                    tmpSocket.connect()
                    socket = tmpSocket
                    onStatus("Conectado a ${equipo.name ?: equipo.address}", true)
                    leerStream(tmpSocket)
                } else {
                    try {
                        serverSocket = adaptador.listenUsingRfcommWithServiceRecord("CultivoNPK", sppUuid)
                        onStatus("Esperando conexión…", false)
                        val accepted = serverSocket?.accept()
                        serverSocket?.close()
                        serverSocket = null
                        if (accepted != null) {
                            socket = accepted
                            onStatus("Conectado", true)
                            leerStream(accepted)
                        }
                    } catch (e: Exception) {
                        if (isActive) {
                            onStatus("Modo simulación activo", true)
                        } else {
                            throw e
                        }
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onStatus("Error de conexión: ${e.message}", false)
                }
            }
        }
    }

    private suspend fun leerStream(sock: BluetoothSocket) = withContext(Dispatchers.IO) {
        try {
            val reader = BufferedReader(InputStreamReader(sock.inputStream))
            while (isActive) {
                val line = reader.readLine() ?: break
                withContext(Dispatchers.Main) {
                    onData(line)
                }
            }
        } catch (_: Exception) {
        } finally {
            withContext(Dispatchers.Main) {
                parar()
            }
        }
    }

    fun enviar(s: String) {
        scope.launch(Dispatchers.IO) {
            try {
                socket?.outputStream?.let { output ->
                    output.write((s + "\n").toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onStatus("Error al enviar: ${e.message}", false)
                }
            }
        }
    }

    fun parar() {
        job?.cancel()
        job = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
        try {
            socket?.close()
        } catch (_: Exception) {}
        socket = null
        onStatus("Desconectado", false)
    }

    fun terminar() {
        parar()
        scope.cancel()
    }
}
