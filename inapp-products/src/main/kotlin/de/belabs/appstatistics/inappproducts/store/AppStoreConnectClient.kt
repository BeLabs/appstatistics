package de.belabs.appstatistics.inappproducts.store

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.vanniktech.locale.Locale
import com.vanniktech.locale.apple.app.store.AppleAppStoreLocale
import com.vanniktech.locale.apple.app.store.appleAppStoreLocale
import de.belabs.appstatistics.AppStoreConnectConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.network.sockets.SocketTimeoutException
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.Date
import kotlin.time.Duration.Companion.seconds

internal class AppStoreConnectClient(
  private val config: AppStoreConnectConfig,
) : AppStoreConnect {
  private val engine = OkHttp.create()
  private val client = HttpClient(engine) {
    install(ContentNegotiation) {
      json(
        Json {
          ignoreUnknownKeys = true
          prettyPrint = false
        },
      )
    }

    install(HttpRequestRetry) {
      exponentialDelay()
      retryOnExceptionIf(maxRetries = 7) { _, throwable ->
        throwable is io.ktor.client.plugins.HttpRequestTimeoutException ||
          throwable is io.ktor.client.network.sockets.ConnectTimeoutException ||
          throwable is io.ktor.client.network.sockets.SocketTimeoutException ||
          throwable.cause is java.net.SocketTimeoutException
      }
    }

    install(HttpTimeout) {
      // Apple sucks. We intentionally decrease it and rather try more times.
      socketTimeoutMillis = 5.seconds.inWholeMilliseconds
    }
  }

  private val baseUrl = "https://api.appstoreconnect.apple.com"

  private fun generateJwt(): String {
    val cleaned = config.privateKeyPem
      .replace("-----BEGIN PRIVATE KEY-----", "")
      .replace("-----END PRIVATE KEY-----", "")
      .replace("\\s".toRegex(), "")

    val keyBytes = Base64.getDecoder().decode(cleaned)
    val keySpec = PKCS8EncodedKeySpec(keyBytes)
    val privateKey = KeyFactory.getInstance("EC").generatePrivate(keySpec) as ECPrivateKey

    val algorithm = Algorithm.ECDSA256(null, privateKey)

    return JWT.create()
      .withKeyId(config.keyId)
      .withIssuer(config.issuerId)
      .withAudience("appstoreconnect-v1")
      .withIssuedAt(Date())
      .withExpiresAt(Date(System.currentTimeMillis() + 15 * 60 * 1000))
      .sign(algorithm)
  }

  override suspend fun getInAppPurchases(
    appAppleId: Long,
  ) = client.get("$baseUrl/v1/apps/$appAppleId/inAppPurchasesV2") {
    header(HttpHeaders.Authorization, "Bearer ${generateJwt()}")
    parameter("limit", 200)
  }.body<InAppPurchasesResponse>()

  override suspend fun getInAppPurchaseLocalizations(
    iapId: String,
  ) = client.get("$baseUrl/v2/inAppPurchases/$iapId/inAppPurchaseLocalizations") {
    header(HttpHeaders.Authorization, "Bearer ${generateJwt()}")
    parameter("limit", 200)
  }.body<LocalizationsResponse>()

  override suspend fun updateInAppPurchaseLocalizations(
    iapId: String,
    localizations: Map<AppleAppStoreLocale, StoreInAppProductListing>,
  ): Pair<String, String> {
    val token = generateJwt()

    // 1. Let's figure out which version we can use!
    val highestVersion = client.get("$baseUrl/v2/inAppPurchases/$iapId/versions") {
      header(HttpHeaders.Authorization, "Bearer $token")
    }.body<VersionsResponse>()
      .data
      .maxByOrNull { it.attributes.version }

    val versionId = when (val state = highestVersion?.attributes?.state) {
      null, AppleState.APPROVED -> {
        val request = CreateVersionRequest(
          type = "inAppPurchaseVersions",
          relationships = VersionRelationships(
            inAppPurchase = Relationship(RelationshipData("inAppPurchases", iapId)),
          ),
        )

        val versionResponse = client.post("$baseUrl/v1/inAppPurchaseVersions") {
          header(HttpHeaders.Authorization, "Bearer $token")
          contentType(ContentType.Application.Json)
          setBody(JsonApiData(request))
        }.body<JsonApiData<ResourceId>>()

        versionResponse.data.id
      }
      AppleState.PREPARE_FOR_SUBMISSION, AppleState.READY_FOR_REVIEW -> highestVersion.id
      AppleState.WAITING_FOR_REVIEW, AppleState.IN_REVIEW -> return """⏳""" to "${state.name.lowercase().replace("_", " ")} ${highestVersion.id} to complete"
      AppleState.MISSING_METADATA -> return """⚠️""" to "missing meta data"
      AppleState.READY_TO_SUBMIT -> return """⚠️""" to "missing meta data"
    }

    // 2. Get the localizations for the current version.
    val versionLocalizations = client.get("$baseUrl/v1/inAppPurchaseVersions/$versionId/localizations") {
      header(HttpHeaders.Authorization, "Bearer $token")
    }.body<LocalizationsResponse>()

    // 3. Create or patch each localization.
    val results = localizations.map { (locale, listing) ->
      require(listing.description.length <= 55) {
        "$iapId $locale ${listing.description} is too long"
      }

      val existing = versionLocalizations.data.firstOrNull { it.attributes.locale == locale.toString() }

      if (existing != null) {
        // If it is re-run, we might have already updated it. In that case we don't want to do anything!
        val isDifferent = existing.attributes.name != listing.title || existing.attributes.description != listing.description

        !isDifferent || try {
          val response = client.patch("$baseUrl/v2/inAppPurchaseLocalizations/${existing.id}") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
              JsonApiData(
                UpdateLocalizationRequest(
                  type = "inAppPurchaseLocalizations",
                  id = existing.id,
                  attributes = UpdateLocalizationAttributes(listing.title, listing.description),
                ),
              ),
            )
          }

          if (!response.status.isSuccess()) {
            error("$iapId $locale failed -> ${response.bodyAsText()}")
          }

          true
        } catch (_: SocketTimeoutException) {
          // Ignore for now. This is anyway incrementally possible.
          false
        }
      } else {
        try {
          val response = client.post("$baseUrl/v2/inAppPurchaseLocalizations") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
              JsonApiData(
                CreateLocalizationRequest(
                  type = "inAppPurchaseLocalizations",
                  attributes = LocalizationAttributes(locale.toString(), listing.title, listing.description),
                  relationships = LocalizationRelationships(
                    version = Relationship(RelationshipData("inAppPurchaseVersions", versionId)),
                  ),
                ),
              ),
            )
          }

          if (!response.status.isSuccess()) {
            error("$iapId $locale (${versionLocalizations.data.joinToString { it.attributes.locale }}) failed -> ${response.bodyAsText()}")
          }

          true
        } catch (_: SocketTimeoutException) {
          // Ignore for now. This is anyway incrementally possible.
          false
        }
      }
    }

    val successful = results.filter { it }
    val success = successful.size == localizations.size

    return """🕵️‍️""" to when (success) {
      true -> "submitted as $versionId"
      false -> "partially submitted (${successful.size} / ${localizations.size}), please re-run"
    }
  }

  override fun close() {
    client.close()
    engine.close()
  }
}

@Suppress("UNCHECKED_CAST") fun <K, V> Map<K?, V>.filterNotNullKeys() = filterKeys { it != null } as Map<K, V>

fun appStoreLocaleOrNull(value: String) = AppleAppStoreLocale.entries.firstOrNull { it.toString() == value }
  ?: Locale.fromOrNull(value)?.appleAppStoreLocale()

@Serializable private data class JsonApiData<T>(
  val data: T,
)

@Serializable private data class CreateVersionRequest(
  val type: String,
  val relationships: VersionRelationships,
)

@Serializable private data class VersionRelationships(
  val inAppPurchase: Relationship,
)

@Serializable private data class CreateLocalizationRequest(
  val type: String,
  val attributes: LocalizationAttributes,
  val relationships: LocalizationRelationships,
)

@Serializable private data class UpdateLocalizationRequest(
  val type: String,
  val id: String,
  val attributes: UpdateLocalizationAttributes,
)

@Serializable private data class LocalizationRelationships(
  val version: Relationship,
)

@Serializable private data class ResourceId(
  val id: String,
  val type: String,
)

@Serializable private data class UpdateLocalizationAttributes(
  val name: String,
  val description: String,
)

@Serializable private data class VersionsResponse(
  val data: List<VersionResource>,
)

@Serializable private data class VersionResource(
  val id: String,
  val attributes: VersionAttributes,
)

@Serializable private data class VersionAttributes(
  val version: Int,
  val state: AppleState,
)
