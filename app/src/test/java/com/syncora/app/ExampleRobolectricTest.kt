package com.syncora.app

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.syncora.app.auth.findActivity
import com.syncora.app.data.createLocalizedContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `createLocalizedContext preserves Activity chain and applies Arabic locale`() {
    val activity = Robolectric.buildActivity(Activity::class.java).create().get()
    val localized = createLocalizedContext(activity, "ar")
    assertSame("findActivity must unwrap back to host Activity", activity, localized.findActivity())
    assertEquals("ar", localized.resources.configuration.locales.get(0).language)
  }
}
