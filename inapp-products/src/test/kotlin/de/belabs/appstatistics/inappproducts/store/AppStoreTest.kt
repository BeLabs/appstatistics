package de.belabs.appstatistics.inappproducts.store

import com.vanniktech.locale.apple.app.store.AppleAppStoreLocale
import com.vanniktech.locale.google.play.store.GooglePlayStoreLocale
import kotlin.test.Test
import kotlin.test.assertEquals

class AppStoreTest {
  @Test fun appStoreLocaleOrNull() {
    assertEquals(expected = AppleAppStoreLocale.ko, actual = appStoreLocaleOrNull("ko"))
    assertEquals(expected = AppleAppStoreLocale.ja, actual = appStoreLocaleOrNull("ja"))
    assertEquals(expected = AppleAppStoreLocale.ru, actual = appStoreLocaleOrNull("ru"))
    assertEquals(expected = AppleAppStoreLocale.zh_Hans, actual = appStoreLocaleOrNull("zh-Hans"))
    assertEquals(expected = AppleAppStoreLocale.zh_Hant, actual = appStoreLocaleOrNull("zh-Hant"))
    assertEquals(expected = AppleAppStoreLocale.zh_Hans, actual = appStoreLocaleOrNull(GooglePlayStoreLocale.zh_CN.toString()))
    assertEquals(expected = AppleAppStoreLocale.zh_Hant, actual = appStoreLocaleOrNull(GooglePlayStoreLocale.zh_TW.toString()))
    assertEquals(expected = AppleAppStoreLocale.zh_Hans, actual = appStoreLocaleOrNull(GooglePlayStoreLocale.zh_HK.toString()))
  }
}
