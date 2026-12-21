package com.example.ahorroruta.places

import android.content.Context
import android.content.pm.PackageManager
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.PlaceTypes
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient

class PlacesAutocompleteManager(
    private val context: Context,
    private val apiKey: String = ""
) {
    private var sessionToken: AutocompleteSessionToken? = null

    init {
        ensurePlacesInitialized()
    }

    private fun getApiKeyFromManifest(): String {
        return try {
            val appInfo = context.packageManager.getApplicationInfo(
                context.packageName,
                PackageManager.GET_META_DATA
            )
            appInfo.metaData?.getString("com.google.android.geo.API_KEY") ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun ensurePlacesInitialized(): Boolean {
        if (Places.isInitialized()) return true
        val key = if (apiKey.isNotBlank()) apiKey else getApiKeyFromManifest()
        if (key.isNotBlank()) {
            return try {
                Places.initializeWithNewPlacesApiEnabled(context.applicationContext, key)
                true
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    private fun getClient(): PlacesClient? {
        if (!ensurePlacesInitialized()) return null
        return try {
            Places.createClient(context)
        } catch (_: Exception) {
            null
        }
    }

    fun startSession(): AutocompleteSessionToken {
        val token = AutocompleteSessionToken.newInstance()
        sessionToken = token
        return token
    }

    fun getSessionToken(): AutocompleteSessionToken {
        return sessionToken ?: startSession()
    }

    fun findPredictions(
        query: String,
        onResult: (List<PlacePredictionItem>) -> Unit
    ) {
        val q = query.trim()
        if (q.isBlank()) {
            onResult(emptyList())
            return
        }

        val client = getClient()
        if (client == null) {
            onResult(emptyList())
            return
        }

        val token = getSessionToken()
        val request = FindAutocompletePredictionsRequest.builder()
            .setSessionToken(token)
            .setQuery(q)
            .setCountries("ES")
            .setTypesFilter(listOf(PlaceTypes.CITIES))
            .build()

        client.findAutocompletePredictions(request)
            .addOnSuccessListener { response ->
                val items = response.autocompletePredictions.map { p ->
                    PlacePredictionItem(
                        placeId = p.placeId,
                        primaryText = p.getPrimaryText(null).toString(),
                        secondaryText = p.getSecondaryText(null).toString(),
                        fullText = p.getFullText(null).toString()
                    )
                }
                onResult(items)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    fun fetchPlaceCoordinates(
        placeId: String,
        onResult: (LatLng?, String?) -> Unit
    ) {
        val client = getClient()
        if (client == null) {
            onResult(null, null)
            return
        }

        val placeFields = listOf(Place.Field.LOCATION, Place.Field.DISPLAY_NAME, Place.Field.ADDRESS_COMPONENTS)
        val requestBuilder = FetchPlaceRequest.builder(placeId, placeFields)
        sessionToken?.let { requestBuilder.setSessionToken(it) }

        client.fetchPlace(requestBuilder.build())
            .addOnSuccessListener { response ->
                val place = response.place
                val location = place.location
                val name = place.displayName ?: ""
                sessionToken = null // Close session after selection
                onResult(location, name)
            }
            .addOnFailureListener {
                sessionToken = null
                onResult(null, null)
            }
    }
}
