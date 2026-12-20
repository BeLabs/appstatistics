package de.belabs.appstatistics.inappproducts.store

import com.vanniktech.locale.apple.app.store.AppleAppStoreLocale
import kotlinx.serialization.Serializable

internal interface AppStoreConnect {
  suspend fun getInAppPurchases(appAppleId: Long): InAppPurchasesResponse
  suspend fun getInAppPurchaseLocalizations(iapId: String): LocalizationsResponse
  suspend fun updateInAppPurchaseLocalizations(
    iapId: String,
    localizations: Map<AppleAppStoreLocale, StoreInAppProductListing>,
  ): Pair<String, String>

  fun close()
}

@Serializable internal data class Relationship(
  val data: RelationshipData,
)

@Serializable internal data class RelationshipData(
  val type: String,
  val id: String,
)

@Serializable internal data class InAppPurchasesResponse(
  val data: List<IapResource>,
)

@Serializable internal data class IapResource(
  val id: String,
  val attributes: IapAttributes,
)

@Serializable internal data class IapAttributes(
  val productId: String,
  val state: AppleState? = null,
)

@Serializable internal data class LocalizationsResponse(
  val data: List<LocalizationResource>,
)

@Serializable internal data class LocalizationResource(
  val id: String,
  val attributes: LocalizationAttributes,
)

@Serializable internal data class LocalizationAttributes(
  val locale: String,
  val name: String,
  val description: String,
  val state: AppleState? = null,
)

enum class AppleState {
  APPROVED,
  PREPARE_FOR_SUBMISSION,
  MISSING_METADATA,
  READY_TO_SUBMIT,
  READY_FOR_REVIEW,
  WAITING_FOR_REVIEW,
  IN_REVIEW,
}
