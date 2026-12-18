package com.example.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.ai.defaultHttpClient
import com.example.core.ActionExecutionResult
import com.example.core.MapsNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder

data class MapPlaceResult(
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val type: String
)

class RaphaelMapas(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : MapsNavigator {

    override fun searchPlaceOrCity(query: String): ActionExecutionResult {
        val clean = query.trim()
        if (clean.isBlank()) {
            return ActionExecutionResult(false, "Indique o país, cidade, endereço ou local a procurar.")
        }
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
        return launchMapIntent(uri, "Mapa aberto para \"$clean\".")
    }

    override fun navigateTo(destination: String): ActionExecutionResult {
        val clean = destination.trim()
        if (clean.isBlank()) {
            return ActionExecutionResult(false, "Indique o destino para iniciar a navegação.")
        }
        val navUri = Uri.parse("google.navigation:q=${Uri.encode(clean)}")
        val primary = launchMapIntent(navUri, "Navegação iniciada para \"$clean\".")
        if (primary.success) return primary

        val fallbackUri = Uri.parse("https://www.openstreetmap.org/search?query=${Uri.encode(clean)}")
        return launchMapIntent(fallbackUri, "Percurso aberto no navegador de mapas para \"$clean\".")
    }

    /**
     * Real geocoding lookup via OpenStreetMap Nominatim — never invents coordinates or routes.
     */
    suspend fun lookupRealPlaces(query: String): Result<List<MapPlaceResult>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext Result.success(emptyList())
        return@withContext runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val req = Request.Builder()
                .url("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=5&addressdetails=1")
                .addHeader("User-Agent", "RaphaelAI-Android/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Serviço de mapas respondeu com HTTP ${resp.code}")
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                val out = mutableListOf<MapPlaceResult>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("display_name")
                    val lat = obj.optString("lat").toDoubleOrNull()
                    val lon = obj.optString("lon").toDoubleOrNull()
                    val type = obj.optString("type", "local")
                    if (name.isNotBlank() && lat != null && lon != null) {
                        out.add(MapPlaceResult(name, lat, lon, type))
                    }
                }
                out
            }
        }
    }

    fun openCoordinatesInMaps(lat: Double, lon: Double, label: String): ActionExecutionResult {
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
        return launchMapIntent(uri, "Localização aberta no mapa.")
    }

    private fun launchMapIntent(uri: Uri, successMsg: String): ActionExecutionResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ActionExecutionResult(true, successMsg)
        } catch (e: Exception) {
            ActionExecutionResult(
                false,
                "Nenhuma aplicação de mapas compatível encontrada (${e.localizedMessage ?: "erro"})."
            )
        }
    }
}
