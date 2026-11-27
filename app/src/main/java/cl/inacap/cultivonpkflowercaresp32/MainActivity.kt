package cl.inacap.cultivonpkflowercaresp32

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity() {
    private val db by lazy { Registro(applicationContext) }
    private val bt get() = getSystemService(BluetoothManager::class.java)?.adapter
    private var usuario by mutableStateOf("")
    private var modo by mutableStateOf("")
    private var estado by mutableStateOf("Desconectado")
    private var activo by mutableStateOf(false)
    private var ocupado by mutableStateOf(false)
    private var led by mutableStateOf("Sin confirmar")
    private var lectura by mutableStateOf<Lectura?>(null)
    private var historial by mutableStateOf(listOf<String>())
    private var equipos by mutableStateOf(listOf<BluetoothDevice>())
    private var aviso by mutableStateOf("")
    private lateinit var enlace: Enlace
    private val permiso = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) preparar() else aviso = "Autoriza Dispositivos cercanos en Ajustes para conectar."
    }

    private fun recibir(s: String) {
        if (modo == "Estación simulada") {
            if (s == "LED_ON" || s == "LED_OFF") {
                led = if (s == "LED_ON") "Encendido" else "Apagado"
                enlace.enviar("OK_" + s)
            }
        } else when (s) {
            "OK_LED_ON" -> led = "Encendido"
            "OK_LED_OFF" -> led = "Apagado"
            else -> {
                val l = runCatching { Lectura.leer(s) }.getOrNull()
                if (l == null) { aviso = "Trama inválida. Se conservó la última lectura válida."; return }
                lectura = l
                runCatching { db.guardar(usuario, modo, l); historial = db.ultimas(usuario) }
                    .onFailure { aviso = "Lectura recibida, error al guardar el historial." }
            }
        }
    }

    private fun preparar() {
        aviso = ""
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED) {
            permiso.launch(Manifest.permission.BLUETOOTH_CONNECT); return
        }
        val adaptador = bt
        if (adaptador?.isEnabled != true) { aviso = "Activa Bluetooth en los ajustes del teléfono."; return }
        if (modo == "Estación simulada") iniciar(adaptador, null)
        else {
            equipos = adaptador.bondedDevices.sortedBy { it.name ?: it.address }
            if (equipos.isEmpty()) aviso = "Empareja los equipos desde Ajustes y vuelve a cargar la lista."
        }
    }
    private fun iniciar(adaptador: BluetoothAdapter, equipo: BluetoothDevice?) {
        lectura = null; led = "Sin confirmar"; aviso = ""; equipos = emptyList()
        enlace.iniciar(adaptador, equipo, modo == "Monitor ESP32")
        ocupado = true
    }
    private fun salirModo() {
        enlace.parar()
        modo = ""; equipos = emptyList(); aviso = ""; lectura = null
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enlace = Enlace({ texto, conectado ->
            estado = texto; activo = conectado
            if (!conectado) ocupado = false
        }, ::recibir)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Cultivo NPK", style = MaterialTheme.typography.headlineLarge)
                        if (usuario.isEmpty()) Login(db) {
                            usuario = it
                            historial = db.ultimas(it)
                        } else if (modo.isEmpty()) {
                            Text("Hola, $usuario. Elige la función de este equipo.")
                            listOf("Estación simulada", "Monitor Android", "Monitor ESP32", "Historial").forEach {
                                Button(onClick = { modo = it }) { Text(it) }
                            }
                            TextButton(onClick = { usuario = ""; historial = emptyList() }) { Text("Cerrar sesión") }
                        } else {
                            Text(modo, style = MaterialTheme.typography.headlineSmall)
                            if (modo == "Historial") {
                                Text("Últimas 20 lecturas recibidas por $usuario")
                                if (historial.isEmpty()) Text("Todavía no hay lecturas guardadas.")
                                historial.forEach { Text(it); HorizontalDivider() }
                            } else {
                                val estacion = modo == "Estación simulada"
                                Text(estado)
                                if (!ocupado) Button(onClick = ::preparar) {
                                    Text(if (estacion) "Esperar al monitor" else "Ver dispositivos vinculados")
                                } else OutlinedButton(onClick = { enlace.parar() }) { Text("Desconectar") }
                                equipos.forEach { d -> OutlinedButton(onClick = { bt?.let { iniciar(it, d) } }) {
                                    Text((d.name ?: "Dispositivo") + " · " + d.address)
                                } }
                                if (estacion) Text("Datos de ejemplo · transmisión cada 5 segundos")
                                else Text("Última muestra · " + if (modo == "Monitor Android") "estación simulada" else "estación física")
                                lectura?.let {
                                    Text("Humedad del suelo   ${it.humedad} %")
                                    Text("Temperatura   ${it.temp} °C")
                                    Text("Luz   ${it.luz} lx")
                                    Text("Conductividad   ${it.ec} µS/cm")
                                } ?: Text("Esperando la primera lectura")
                                Text("LED de prueba · $led")
                                if (!estacion && activo) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { led = "Esperando confirmación"; enlace.enviar("LED_ON") }) { Text("Encender") }
                                    OutlinedButton(onClick = { led = "Esperando confirmación"; enlace.enviar("LED_OFF") }) { Text("Apagar") }
                                }
                                LaunchedEffect(activo, modo) {
                                    if (activo && estacion) {
                                        var i = 0
                                        while (true) {
                                            val l = Lectura(18.0 + i, 42+i, 12400+i*150, 560+i*5)
                                            lectura = l; enlace.enviar(l.mensaje())
                                            i = (i+1)%6; delay(5000)
                                        }
                                    }
                                }
                            }
                            if (aviso.isNotEmpty()) Text(aviso)
                            TextButton(onClick = ::salirModo) { Text("Volver al menú") }
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { enlace.terminar(); db.close(); super.onDestroy() }
}

@Composable
private fun Login(db: Registro, entrar: (String) -> Unit) {
    var nombre by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var mensaje by remember { mutableStateOf("") }
    var solicitud by remember { mutableStateOf<Boolean?>(null) }
    Text("Acceso local", style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(nombre, { nombre = it }, label = { Text("Usuario") }, singleLine = true, enabled = solicitud == null)
    OutlinedTextField(clave, { clave = it }, label = { Text("Contraseña") }, singleLine = true,
        enabled = solicitud == null, visualTransformation = PasswordVisualTransformation())
    Text("En el primer uso, crea una cuenta con una contraseña de al menos 10 caracteres.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = solicitud == null, onClick = { solicitud = false }) { Text("Ingresar") }
        OutlinedButton(enabled = solicitud == null, onClick = { solicitud = true }) { Text("Crear cuenta") }
    }
    Text(if (solicitud != null) "Verificando…" else mensaje)
    LaunchedEffect(solicitud) {
        val alta = solicitud ?: return@LaunchedEffect
        val u = nombre.trim()
        val p = clave
        val ok = withContext(Dispatchers.IO) { runCatching { db.acceso(u, p, alta) }.getOrDefault(false) }
        solicitud = null
        if (ok && !alta) { clave = ""; entrar(u) }
        else mensaje = if (ok) "Cuenta creada. Pulsa Ingresar."
        else if (alta) "Revisa los campos o elige otro nombre de usuario."
        else "Usuario o contraseña incorrectos."
    }
}
