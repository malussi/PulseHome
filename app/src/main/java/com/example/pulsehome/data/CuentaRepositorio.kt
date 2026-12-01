package com.example.pulsehome.data

import com.example.pulsehome.model.PerfilUsuario
import com.example.pulsehome.model.esErrorDeCredencial
import com.example.pulsehome.model.esNombreValido
import com.example.pulsehome.model.mensajeDeErrorAuth
import com.example.pulsehome.model.perfilAMapa
import com.example.pulsehome.model.perfilDesdeMapa
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

// Resultado de una operación de cuenta: o salió bien o trae el mensaje para mostrar al usuario.
sealed interface ResultadoOp {
    data object Ok : ResultadoOp
    // "porCredenciales" es true cuando el fallo fue una contraseña o usuario incorrectos
    // (solo esos intentos cuentan para el bloqueo del login, no los fallos de red).
    data class Error(val mensaje: String, val porCredenciales: Boolean = false) : ResultadoOp
}

// Todo lo que la app hace con Firebase Authentication y con el perfil en Cloud Firestore.
// Las contraseñas solo viajan hacia Firebase (cifradas por HTTPS): la app nunca las guarda.
class CuentaRepositorio {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    private val _uid = MutableStateFlow(auth.currentUser?.uid)

    // uid del usuario con sesión iniciada, o null si no hay sesión.
    val uid: StateFlow<String?> = _uid

    private val _sesionLista = MutableStateFlow(auth.currentUser != null)

    // true cuando hay sesión y el perfil ya se copió al celular. La lectura de dispositivos espera a este valor.
    val sesionLista: StateFlow<Boolean> = _sesionLista

    // Lo llaman Login y Registro después de aplicar el perfil.
    fun marcarSesionLista() {
        if (auth.currentUser != null) _sesionLista.value = true
    }

    // uid leído directo de Firebase (el StateFlow se actualiza un instante después de iniciar sesión).
    val uidActual: String? get() = auth.currentUser?.uid

    // Las escrituras de perfil que no esperan resultado se hacen en este alcance propio.
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        auth.addAuthStateListener {
            _uid.value = it.currentUser?.uid
            if (it.currentUser == null) _sesionLista.value = false
        }
    }

    val sesionIniciada: Boolean get() = auth.currentUser != null
    val correo: String get() = auth.currentUser?.email ?: ""
    val nombreEnAuth: String get() = auth.currentUser?.displayName ?: ""

    // true si la cuenta entra solo con Google (no tiene contraseña propia).
    val usaSoloGoogle: Boolean
        get() {
            val proveedores = auth.currentUser?.providerData?.map { it.providerId }.orEmpty()
            return "google.com" in proveedores && "password" !in proveedores
        }

    // ---------- Cuenta ----------

    suspend fun registrar(perfil: PerfilUsuario, contrasena: String): ResultadoOp = operar {
        val usuario = auth.createUserWithEmailAndPassword(perfil.correo, contrasena).esperar().user
            ?: throw IllegalStateException("Firebase no devolvió el usuario")
        // El resto es complementario: la cuenta ya existe. Si falla, el perfil se vuelve a
        // crear en el siguiente inicio de sesión.
        runCatching {
            usuario.updateProfile(
                UserProfileChangeRequest.Builder().setDisplayName(perfil.nombre).build()
            ).esperar()
        }
        runCatching {
            db.collection(USUARIOS).document(usuario.uid)
                .set(perfilAMapa(perfil) + ("creadoEn" to FieldValue.serverTimestamp()))
                .esperar()
        }
    }

    suspend fun ingresar(correo: String, contrasena: String): ResultadoOp = operar {
        auth.signInWithEmailAndPassword(correo, contrasena).esperar()
    }

    // Entra con la credencial que entregó Google. Si la cuenta es nueva, crea su perfil.
    suspend fun ingresarConGoogle(credencial: AuthCredential): ResultadoOp = operar {
        val usuario = auth.signInWithCredential(credencial).esperar().user
            ?: throw IllegalStateException("Firebase no devolvió el usuario")
        // El perfil es complementario: si falla, se vuelve a crear en el siguiente inicio de sesión.
        runCatching { asegurarPerfil(usuario) }
    }

    // Firebase no avisa si el correo existe o no: el mensaje al usuario es siempre el mismo.
    // Si el correo no tiene cuenta se responde igual que si la tuviera.
    suspend fun recuperar(correo: String): ResultadoOp =
        when (val r = operar { auth.sendPasswordResetEmail(correo).esperar() }) {
            is ResultadoOp.Error -> if (r.porCredenciales) ResultadoOp.Ok else r
            else -> r
        }

    // Vuelve a verificar la contraseña actual y recién entonces la cambia.
    suspend fun cambiarContrasena(actual: String, nueva: String): ResultadoOp = operar(
        mensajeCredencial = "La contraseña actual no es correcta"
    ) {
        val usuario = auth.currentUser ?: throw IllegalStateException("Sin sesión")
        val correo = usuario.email ?: throw IllegalStateException("Sin correo")
        usuario.reauthenticate(EmailAuthProvider.getCredential(correo, actual)).esperar()
        usuario.updatePassword(nueva).esperar()
    }

    suspend fun actualizarNombre(nombre: String): ResultadoOp = operar {
        val usuario = auth.currentUser ?: throw IllegalStateException("Sin sesión")
        usuario.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(nombre).build()).esperar()
        escribirPerfil(usuario, mapOf("nombre" to nombre))
    }

    fun cerrarSesion() = auth.signOut()

    // Al abrir la app se comprueba con Firebase que la cuenta siga existiendo y habilitada.
    // Si se borró o se deshabilitó, se cierra la sesión. Sin red o con demora no se cierra:
    // la persona puede seguir usando la app y la comprobación se repite en la próxima apertura.
    suspend fun sesionSigueVigente(): Boolean {
        val usuario = auth.currentUser ?: return false
        return try {
            withTimeoutOrNull(4_000L) { usuario.reload().esperar() }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidUserException) {
            false // cuenta eliminada o deshabilitada
        } catch (e: Exception) {
            true // error de red u otro: no se expulsa a nadie
        }
    }

    // Elimina la cuenta y todos sus datos: vuelve a pedir la contraseña, ejecuta "antes" (borra los
    // dispositivos y sus lecturas), borra las alertas y el perfil de Firestore y por último la
    // cuenta de Firebase Authentication.
    suspend fun eliminarCuenta(contrasena: String, antes: suspend () -> Unit = {}): ResultadoOp = operar(
        mensajeCredencial = "La contraseña no es correcta"
    ) {
        val usuario = auth.currentUser ?: throw IllegalStateException("Sin sesión")
        val correo = usuario.email ?: throw IllegalStateException("Sin correo")
        eliminarDatosYCuenta(usuario, EmailAuthProvider.getCredential(correo, contrasena), antes)
    }

    // Lo mismo para las cuentas que entran con Google: se confirma con una credencial nueva de Google.
    suspend fun eliminarCuentaConGoogle(credencial: AuthCredential, antes: suspend () -> Unit = {}): ResultadoOp =
        operar {
            val usuario = auth.currentUser ?: throw IllegalStateException("Sin sesión")
            eliminarDatosYCuenta(usuario, credencial, antes)
        }

    private suspend fun eliminarDatosYCuenta(
        usuario: FirebaseUser, credencial: AuthCredential, antes: suspend () -> Unit
    ) {
        usuario.reauthenticate(credencial).esperar()
        antes()
        val perfil = db.collection(USUARIOS).document(usuario.uid)
        // Las alertas se borran en tandas (Firestore permite hasta 500 operaciones por lote).
        while (true) {
            val tanda = perfil.collection("alertas").limit(400).get().esperar()
            if (tanda.isEmpty) break
            val lote = db.batch()
            tanda.documents.forEach { lote.delete(it.reference) }
            lote.commit().esperar()
        }
        perfil.delete().esperar()
        usuario.delete().esperar()
    }

    // ---------- Perfil en Firestore ----------

    // Devuelve null si no hay sesión, no hay red o el documento no existe o es inválido.
    suspend fun cargarPerfil(): PerfilUsuario? {
        val usuario = auth.currentUser ?: return null
        return try {
            val doc = db.collection(USUARIOS).document(usuario.uid).get().esperar()
            perfilDesdeMapa(doc.data, usuario.email ?: "")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    // Crea el perfil de una cuenta nueva de Google (nombre y correo salen de la cuenta de Google).
    private suspend fun asegurarPerfil(usuario: FirebaseUser) {
        val ref = db.collection(USUARIOS).document(usuario.uid)
        if (ref.get().esperar().exists()) return
        val correo = (usuario.email ?: "").trim().lowercase()
        val nombre = usuario.displayName?.trim()?.takeIf { esNombreValido(it) } ?: "Usuario"
        ref.set(
            mapOf<String, Any>("nombre" to nombre, "correo" to correo, "creadoEn" to FieldValue.serverTimestamp())
        ).esperar()
    }

    // Actualiza campos del perfil. Si el documento todavía no existe (por ejemplo porque falló al
    // registrarse), lo crea completo: las reglas de Firestore exigen nombre y correo en todo documento.
    private suspend fun escribirPerfil(usuario: FirebaseUser, cambios: Map<String, Any>) {
        val ref = db.collection(USUARIOS).document(usuario.uid)
        val existe = try { ref.get().esperar().exists() } catch (e: CancellationException) { throw e } catch (e: Exception) { true }
        if (existe) {
            ref.set(cambios, SetOptions.merge()).esperar()
        } else {
            val correo = (usuario.email ?: "").trim().lowercase()
            val nombre = usuario.displayName?.takeIf { esNombreValido(it) } ?: "Usuario"
            ref.set(
                mapOf<String, Any>("nombre" to nombre, "correo" to correo) + cambios +
                    ("creadoEn" to FieldValue.serverTimestamp())
            ).esperar()
        }
    }

    // ---------- Ayudas internas ----------

    private suspend fun operar(
        mensajeCredencial: String? = null,
        bloque: suspend () -> Unit
    ): ResultadoOp = try {
        bloque()
        ResultadoOp.Ok
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val codigo = codigoDeError(e)
        val porCredenciales = esErrorDeCredencial(codigo)
        ResultadoOp.Error(
            if (mensajeCredencial != null && porCredenciales) mensajeCredencial
            else mensajeDeErrorAuth(codigo),
            porCredenciales
        )
    }

    private fun codigoDeError(e: Exception): String? = when (e) {
        is FirebaseAuthException -> e.errorCode
        is FirebaseNetworkException -> "ERROR_NETWORK_REQUEST_FAILED"
        is FirebaseTooManyRequestsException -> "ERROR_TOO_MANY_REQUESTS"
        else -> null
    }

    companion object {
        private const val USUARIOS = "users"
    }
}

// Convierte una tarea de Firebase en una función suspendida.
internal suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { continuacion ->
    addOnSuccessListener { continuacion.resume(it) }
    addOnFailureListener { continuacion.resumeWithException(it) }
}
