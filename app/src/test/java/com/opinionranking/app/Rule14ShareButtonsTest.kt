package com.opinionranking.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 가이드 14번 — '앱 공유하기' · '개발자의 다른 앱 보기' 버튼 검증.
 * 1) 문의하기 · 앱 정보(설정) 화면 맨 위 첫 카드에 두 버튼이 실제로 있고,
 * 2) 앱 공유하기는 ACTION_SEND(text/plain) + Play 스토어 링크,
 *    개발자의 다른 앱 보기는 ACTION_VIEW + https://jootaanim.github.io/ 인텐트를 내며,
 * 3) 10개 언어 문자열이 모두 있고 금지어·인앱 결제 흔적이 0건인지 확인한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class Rule14ShareButtonsTest {

    private fun moduleDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "src/main/res").isDirectory) cwd else File(cwd, "app")
    }

    private fun idle(rounds: Int = 10) {
        for (i in 0 until rounds) {
            Thread.sleep(60)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun seedCache() {
        val today = java.time.LocalDate.now().toString()
        val json = """
            {
              "updated_at": ${System.currentTimeMillis() / 1000},
              "categories": [{"key": "politics", "name": "정치"}],
              "outlets": [{"key": "chosun", "name": "조선일보", "short": "조선", "count": 1, "counts": {"politics": 1}, "status": "ok"}],
              "items": [{
                "id": "chosun-politics-1", "source": "chosun", "category": "politics",
                "type": "기사", "title": "테스트 기사 제목", "url": "https://www.chosun.com/test",
                "author": "테스트", "rank": 1, "rank_type": "인기", "published_date": "$today"
              }]
            }
        """.trimIndent()
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("opinion_cache", Context.MODE_PRIVATE)
            .edit().putString("json", json).putLong("fetched_at", System.currentTimeMillis()).commit()
    }

    private fun collectViews(v: View, out: MutableList<View>) {
        out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) collectViews(v.getChildAt(i), out)
    }

    private fun findTextViewByText(root: View, text: String): TextView? {
        val all = ArrayList<View>()
        collectViews(root, all)
        return all.filterIsInstance<TextView>().firstOrNull { it.text?.toString() == text }
    }

    private fun findViewByDesc(root: View, desc: String): View? {
        val all = ArrayList<View>()
        collectViews(root, all)
        return all.firstOrNull { it.contentDescription?.toString() == desc }
    }

    private fun findScrollView(root: View): ScrollView? {
        val all = ArrayList<View>()
        collectViews(root, all)
        return all.filterIsInstance<ScrollView>().firstOrNull()
    }

    @Test
    fun infoScreen_hasShareAndDeveloperButtonsAtTop_andEmitsCorrectIntents() {
        seedCache()
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val decor = act.window.decorView

        // 헤더의 ⓘ(문의하기 · 앱 정보) 버튼을 눌러 설정 화면을 연다.
        val infoBtn = findViewByDesc(decor, act.getString(R.string.contact_open))
        assertNotNull("헤더에 문의하기 · 앱 정보 버튼이 있어야 한다", infoBtn)
        infoBtn!!.performClick()
        idle()

        val shareLabel = act.getString(R.string.share_app_button)
        val devLabel = act.getString(R.string.open_developer_apps_button)
        val shareBtn = findTextViewByText(decor, shareLabel)
        val devBtn = findTextViewByText(decor, devLabel)
        assertNotNull("'앱 공유하기' 버튼이 문의하기 화면에 있어야 한다", shareBtn)
        assertNotNull("'개발자의 다른 앱 보기' 버튼이 문의하기 화면에 있어야 한다", devBtn)

        // 두 버튼은 설정 화면 맨 위(첫 번째 카드)에 있어야 한다.
        val scroll = findScrollView(decor)
        assertNotNull("문의하기 화면 스크롤 영역이 있어야 한다", scroll)
        val contentColumn = scroll!!.getChildAt(0) as ViewGroup
        val firstCard = contentColumn.getChildAt(0) as ViewGroup
        assertNotNull("첫 번째 카드에 '앱 공유하기' 버튼이 있어야 한다", findTextViewByText(firstCard, shareLabel))
        assertNotNull("첫 번째 카드에 '개발자의 다른 앱 보기' 버튼이 있어야 한다", findTextViewByText(firstCard, devLabel))
        assertTrue("카드가 2개 이상 있어야 한다", contentColumn.childCount >= 2)
        val contactHeading = act.getString(R.string.contact_heading)
        assertNotNull(
            "문의하기 카드가 공유 카드 아래에 있어야 한다",
            findTextViewByText(contentColumn.getChildAt(1), contactHeading)
        )

        // 1) 앱 공유하기 → 시스템 공유 시트(ACTION_CHOOSER → ACTION_SEND text/plain)
        shareBtn!!.performClick()
        idle(2)
        val chooser = shadowOf(act).nextStartedActivity
        assertNotNull("앱 공유하기는 인텐트를 시작해야 한다", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull("공유 시트 안에 ACTION_SEND 인텐트가 있어야 한다", send)
        assertEquals(Intent.ACTION_SEND, send!!.action)
        assertEquals("text/plain", send.type)
        val shared = send.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        assertTrue("공유 문구에 앱 이름이 있어야 한다: $shared", shared.contains(act.getString(R.string.app_name)))
        assertTrue(
            "공유 문구에 Play 스토어 링크가 있어야 한다: $shared",
            shared.contains("https://play.google.com/store/apps/details?id=com.opinionranking.app")
        )
        assertTrue("공유 문구에 간단 소개가 있어야 한다: $shared", shared.length > 30)

        // 2) 개발자의 다른 앱 보기 → ACTION_VIEW https://jootaanim.github.io/
        devBtn!!.performClick()
        idle(2)
        val view = shadowOf(act).nextStartedActivity
        assertNotNull("개발자의 다른 앱 보기는 인텐트를 시작해야 한다", view)
        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals(Uri.parse("https://jootaanim.github.io/"), view.data)
    }

    @Test
    fun shareAndDeveloperStrings_existInAllTenLocales() {
        val resDir = File(moduleDir(), "src/main/res")
        val locales = listOf(
            "values",          // ko (기본)
            "values-en",       // en
            "values-ja",       // ja
            "values-zh-rTW",   // zh-TW
            "values-es",       // es
            "values-pt-rBR",   // pt-BR
            "values-de",       // de
            "values-fr",       // fr
            "values-in",       // id
            "values-vi",       // vi
        )
        val requiredKeys = listOf(
            "share_card_heading",
            "share_card_sub",
            "share_app_button",
            "open_developer_apps_button",
            "share_app_chooser_title",
            "share_app_message",
            "share_app_not_found",
            "open_link_failed",
        )
        for (locale in locales) {
            val file = File(resDir, "$locale/strings.xml")
            assertTrue("$locale/strings.xml 이 있어야 한다", file.isFile)
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val strings = HashMap<String, String>()
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as org.w3c.dom.Element
                strings[el.getAttribute("name")] = el.textContent ?: ""
            }
            for (key in requiredKeys) {
                val v = strings[key]
                assertTrue("$locale 에 $key 문자열이 있어야 한다", !v.isNullOrBlank())
            }
            val msg = strings["share_app_message"]!!
            assertTrue("$locale share_app_message 에 %1\$s 가 있어야 한다", msg.contains("%1\$s"))
            assertTrue("$locale share_app_message 에 %2\$s 가 있어야 한다", msg.contains("%2\$s"))
        }
    }

    @Test
    fun noForbiddenWordsAndNoInAppPurchase() {
        val appDir = moduleDir()
        // 검사어를 리터럴로 두면 이 테스트 파일 자체가 걸리므로 조각을 이어 붙여 만든다.
        val forbidden = listOf("토" + "스", "To" + "ss", "피" + "클", "Pic" + "kle")
        val inAppPurchase = listOf("bil" + "ling", "remove" + "_" + "ads")

        val files = ArrayList<File>()
        fun walk(f: File) {
            if (f.isDirectory) {
                f.listFiles()?.forEach { walk(it) }
            } else if (f.isFile && (f.extension == "kt" || f.extension == "xml" || f.name.endsWith(".kts"))) {
                files.add(f)
            }
        }
        walk(File(appDir, "src/main"))
        walk(File(appDir, "src/test"))
        File(appDir, "build.gradle.kts").takeIf { it.isFile }?.let { files.add(it) }

        assertTrue("검사할 소스 파일이 있어야 한다", files.isNotEmpty())
        for (f in files) {
            val text = f.readText(Charsets.UTF_8)
            for (w in forbidden) {
                assertFalse("금지어가 ${f.name} 에 있으면 안 된다", text.contains(w))
            }
            for (w in inAppPurchase) {
                assertFalse("인앱 결제 흔적이 ${f.name} 에 있으면 안 된다", text.contains(w, ignoreCase = true))
            }
        }
    }
}
