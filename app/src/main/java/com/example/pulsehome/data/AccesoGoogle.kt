package com.example.pulsehome.data

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.GoogleAuthProvider

// Resultado de pedirle a Google una cuenta: o trae la credencial para Firebase o el mensaje para mostrar.
sealed interface ResultadoGoogle {
    data class Ok(val credencial: AuthCredential) : ResultadoGoogle
    data class Error(val mensaje: String) : ResultadoGoogle
}

// Muestra el selector de cuentas de Google (Credential Manager) y devuelve la credencial que
// Firebase Authentication necesita. La app nunca ve la contraseña de Google.
suspend fun pedirCredencialGoogle(actividad: Activity): ResultadoGoogle {
    val idCliente = idClienteGoogle(actividad)
    if (idCliente.isBlank()) {
        return ResultadoGoogle.Error("Google todavía no está configurado en esta app")
    }
    val opcion = GetGoogleIdOption.Builder()
        .setServerClientId(idCliente)
        .setFilterByAuthorizedAccounts(false) // muestra todas las cuentas del celular
        .build()
    val pedido = GetCredentialRequest.Builder().addCredentialOption(opcion).build()
    return try {
        val credencial = CredentialManager.create(actividad).getCredential(actividad, pedido).credential
        if (credencial is CustomCredential &&
            credencial.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val token = GoogleIdTokenCredential.createFrom(credencial.data).idToken
            ResultadoGoogle.Ok(GoogleAuthProvider.getCredential(token, null))
        } else {
            ResultadoGoogle.Error("No se pudo leer la cuenta de Google")
        }
    } catch (e: GetCredentialCancellationException) {
        ResultadoGoogle.Error("Cancelaste el inicio con Google")
    } catch (e: NoCredentialException) {
        ResultadoGoogle.Error("No hay una cuenta de Google en este celular")
    } catch (e: GoogleIdTokenParsingException) {
        ResultadoGoogle.Error("No se pudo leer la cuenta de Google")
    } catch (e: GetCredentialException) {
        ResultadoGoogle.Error("No se pudo iniciar con Google. Inténtalo de nuevo")
    }
}

// El ID de cliente web lo genera solo el plugin de Google Services a partir de google-services.json,
// pero solo cuando Google está activado como método de acceso en Firebase. Se busca por nombre para
// que la app compile igual antes de ese paso. Si no existe, devuelve vacío.
private fun idClienteGoogle(contexto: Context): String {
    val recurso = contexto.resources.getIdentifier("default_web_client_id", "string", contexto.packageName)
    return if (recurso == 0) "" else contexto.getString(recurso)
}
