package ch.asds.mobile

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.core.view.descendants
import android.view.View
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.*
import org.junit.Test

class RC2LayoutTest {
    @Test fun keyboardInsetsForNativeEntry() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        check(android.os.Build.MODEL.contains("sdk"))
        check(android.provider.Settings.Global.getInt(ctx.contentResolver,android.provider.Settings.Global.AIRPLANE_MODE_ON,0)==1)
        AppSettings.ensureV171SecurityDefaults(ctx)
        val enabled=AppSettings.biometricEnabled(ctx)
        val store=R1Store(ctx)
        val original=store.draft()
        AppSettings.setBiometricEnabled(ctx,false)
        try {
            ActivityScenario.launch(R1CaptureActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val content=it.findViewById<android.view.ViewGroup>(android.R.id.content)
                    val field=content.descendants.filterIsInstance<android.widget.EditText>().last()
                    assertTrue(field.requestFocus())
                    field.windowInsetsController!!.show(android.view.WindowInsets.Type.ime())
                }
                var visible=false
                for (i in 1..20) {
                    Thread.sleep(200)
                    scenario.onActivity {
                        val screen=it.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
                        val inset=screen.rootWindowInsets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                        visible=inset>0 && screen.paddingBottom>=inset && screen.height>screen.paddingBottom
                    }
                    if(visible) break
                }
                assertTrue("Tastatur muss bei sichtbarem Formular Platz haben",visible)
            }
        } finally {
            AppSettings.setBiometricEnabled(ctx,enabled)
            store.saveDraft(original)
        }
    }

    @Test fun offlineNavigationDuringOverloadAndRotation() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        check(android.provider.Settings.Global.getInt(ctx.contentResolver,android.provider.Settings.Global.AIRPLANE_MODE_ON,0)==1)
        AppSettings.ensureV171SecurityDefaults(ctx)
        val biometrics=AppSettings.biometricEnabled(ctx)
        AppSettings.setBiometricEnabled(ctx,false)
        val code=InstrumentationRegistry.getArguments().getString("overload")?.toInt()?:508
        require(code in setOf(503,504,508))
        PortalLoad.shared.observe(code,"60")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.openOfflineCapture() }
                val inst=InstrumentationRegistry.getInstrumentation()
                for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)) {
                    scenario.onActivity { it.requestedOrientation=orientation }
                    Thread.sleep(1600)
                    inst.waitForIdleSync()
                    scenario.onActivity {
                        val root=it.findViewById<View>(R.id.root)
                        val nav=it.findViewById<BottomNavigationView>(R.id.bottomNavigation)
                        val web=it.findViewById<WebView>(R.id.webView)
                        assertEquals(if(orientation==ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
                            Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT,
                            it.resources.configuration.orientation)
                        val bars = root.rootWindowInsets.getInsets(android.view.WindowInsets.Type.systemBars())
                        val header=it.findViewById<View>(R.id.appHeader)
                        assertTrue(header.paddingTop>=bars.top && nav.paddingBottom>=bars.bottom)
                        assertTrue(root.height>nav.height && nav.bottom<=root.height)
                        assertTrue(nav.isShown && nav.menu.size()==5)
                        assertTrue(web.isShown && web.width>0 && web.height>0)
                        for(id in listOf(R.id.navAppointments,R.id.navTime,R.id.navTrips,R.id.navMore,R.id.navHome)){
                            nav.selectedItemId=id
                            assertEquals(id,nav.selectedItemId)
                        }
                    }
                }
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            }
        } finally { AppSettings.setBiometricEnabled(ctx,biometrics) }
    }
}
