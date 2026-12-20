package de.belabs.appstatistics.storereviews

import com.vanniktech.locale.Language
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import org.junit.Test
import kotlin.test.assertEquals

class ReviewFormatterTest {
  private val timeZone = TimeZoneContext.System.get("Europe/Berlin")

  @Test fun text1StarNoVersion() {
    val reviewFormatter = ReviewFormatter(Language.GERMAN, timeZone)

    assertEquals(
      expected = """
        ★☆☆☆☆ - Me - My App (Android) - 23.09.2020, 08:54:39

        Really nice app. 1 stars
      """.trimIndent(),
      actual = reviewFormatter.asText("My App", "Android", review1Star.copy(version = null)),
    )
  }

  @Test fun text5Stars() {
    val reviewFormatter = ReviewFormatter(Language.ENGLISH, timeZone)

    assertEquals(
      expected = """
        ★★★★★ - Me - App (iOS) v1.0.0 - Sep 23, 2020, 8:54:39 AM

        5 Stars title

        Really nice app. 5 stars
      """.trimIndent(),
      actual = reviewFormatter.asText("App", "iOS", review5Stars),
    )
  }

  @Test fun markdown1StarVersionNull() {
    val reviewFormatter = ReviewFormatter(Language.GERMAN, timeZone)

    assertEquals(
      expected = """
        ★☆☆☆☆
        >Really nice app. 1 stars
        von *Me* am _23.09.2020, 08:54:39_
      """.trimIndent(),
      actual = reviewFormatter.asMarkdown(review1Star.copy(version = null)),
    )
  }

  @Test fun markdown5Stars() {
    val reviewFormatter = ReviewFormatter(Language.ENGLISH, timeZone)

    assertEquals(
      expected = """
        ★★★★★
        >*5 Stars title*
        >Really nice app. 5 stars
        by *Me* on _Sep 23, 2020, 8:54:39 AM_ with version _1.0.0_
      """.trimIndent(),
      actual = reviewFormatter.asMarkdown(review5Stars),
    )
  }
}
