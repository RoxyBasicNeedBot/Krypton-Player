package dev.roxy.kryptonplayer.core.data.modules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KryptonModuleManifestParserTest {

    @Test
    fun normalizeModuleUrl_normalizesValidHttpsAndGitHubInputs() {
        assertEquals(
            "https://github.com/realidkroo/pearmochy.git",
            KryptonModuleManifestParser.normalizeModuleUrl("https://github.com/realidkroo/pearmochy.git"),
        )
        assertEquals(
            "https://github.com/realidkroo/pearmochy",
            KryptonModuleManifestParser.normalizeModuleUrl("github.com/realidkroo/pearmochy"),
        )
        assertEquals(
            "https://github.com/realidkroo/pearmochy",
            KryptonModuleManifestParser.normalizeModuleUrl("www.github.com/realidkroo/pearmochy"),
        )
        assertEquals(
            "https://github.com/realidkroo/pearmochy",
            KryptonModuleManifestParser.normalizeModuleUrl("  https://www.github.com/realidkroo/pearmochy  "),
        )
    }

    @Test
    fun normalizeModuleUrl_rejectsInsecureAndInvalidInputs() {
        assertNull(KryptonModuleManifestParser.normalizeModuleUrl("http://github.com/realidkroo/pearmochy"))
        assertNull(KryptonModuleManifestParser.normalizeModuleUrl("http://example.com/manifest.json"))
        assertNull(KryptonModuleManifestParser.normalizeModuleUrl(""))
        assertNull(KryptonModuleManifestParser.normalizeModuleUrl("   \t\n  "))
        assertNull(KryptonModuleManifestParser.normalizeModuleUrl("github.com/realidkroo/pear mochy"))
        assertNull(KryptonModuleManifestParser.normalizeModuleUrl("ftp://example.com/mod.zip"))
    }

    @Test
    fun parseModuleUrl_parsesAllSupportedFormatsAndRejectsIssues() {
        assertEquals(
            ParsedModuleUrl.GitHubRepo("realidkroo", "pearmochy"),
            KryptonModuleManifestParser.parseModuleUrl("https://github.com/realidkroo/pearmochy.git"),
        )
        assertEquals(
            ParsedModuleUrl.GitHubReleaseTag("realidkroo", "pearmochy", "v1.2.0"),
            KryptonModuleManifestParser.parseModuleUrl("https://github.com/realidkroo/pearmochy/releases/tag/v1.2.0"),
        )
        val assetUrl = "https://github.com/realidkroo/pearmochy/releases/download/v1.2.0/pearmochy.mochyymodule.zip"
        assertEquals(
            ParsedModuleUrl.GitHubDirectAsset(assetUrl),
            KryptonModuleManifestParser.parseModuleUrl(assetUrl),
        )
        assertEquals(
            ParsedModuleUrl.GitHubTree("realidkroo", "pearmochy", "main", "packages/look"),
            KryptonModuleManifestParser.parseModuleUrl("https://github.com/realidkroo/pearmochy/tree/main/packages/look"),
        )
        assertEquals(
            ParsedModuleUrl.GitHubTree("realidkroo", "pearmochy", "main", null),
            KryptonModuleManifestParser.parseModuleUrl("https://github.com/realidkroo/pearmochy/tree/main"),
        )
        assertEquals(
            ParsedModuleUrl.GitHubBlobManifest(
                owner = "realidkroo",
                repo = "pearmochy",
                branch = "main",
                path = "manifest.json",
                rawUrl = "https://raw.githubusercontent.com/realidkroo/pearmochy/main/manifest.json",
            ),
            KryptonModuleManifestParser.parseModuleUrl("https://github.com/realidkroo/pearmochy/blob/main/manifest.json"),
        )
        val directManifestUrl = "https://example.com/theme/manifest.json"
        assertEquals(
            ParsedModuleUrl.DirectManifest(directManifestUrl),
            KryptonModuleManifestParser.parseModuleUrl(directManifestUrl),
        )
        val directZipUrl = "https://example.com/theme/pearmochy.kryptonmodule.zip"
        assertEquals(
            ParsedModuleUrl.DirectZip(directZipUrl),
            KryptonModuleManifestParser.parseModuleUrl(directZipUrl),
        )
        assertNull(
            KryptonModuleManifestParser.parseModuleUrl("https://github.com/realidkroo/pearmochy/issues/42"),
        )
    }

    @Test
    fun isLikelyPwaManifest_distinguishesPwaFromModuleManifest() {
        val pwa = KryptonModuleManifestParser.parseJsonObject(
            """
            {
              "name": "Web App",
              "short_name": "App",
              "start_url": "/",
              "display": "standalone",
              "icons": [{ "src": "/icon.png", "sizes": "192x192" }]
            }
            """.trimIndent(),
        )
        val module = KryptonModuleManifestParser.parseJsonObject(
            """
            {
              "id": "pearmochy",
              "name": "Pearmochy",
              "version": "1.0.0",
              "look": { "pureBlack": true },
              "settings": []
            }
            """.trimIndent(),
        )
        val moduleWithIcons = KryptonModuleManifestParser.parseJsonObject(
            """
            {
              "id": "hybrid",
              "short_name": "Hybrid",
              "icons": [],
              "theme": { "colors": { "accent": "#2F8FFF" } }
            }
            """.trimIndent(),
        )
        assertNotNull(pwa)
        assertNotNull(module)
        assertNotNull(moduleWithIcons)
        assertTrue(KryptonModuleManifestParser.isLikelyPwaManifest(pwa!!))
        assertFalse(KryptonModuleManifestParser.isLikelyPwaManifest(module!!))
        assertFalse(KryptonModuleManifestParser.isLikelyPwaManifest(moduleWithIcons!!))
    }

    @Test
    fun parseSettings_readsPagesGroupsWhenConditionsFloatDefaultAndLookMap() {
        val root = KryptonModuleManifestParser.parseJsonObject(
            """
            {
              "settings": [
                {
                  "key": "liquidness",
                  "label": "Liquidness",
                  "type": "slider",
                  "min": 0,
                  "max": 1,
                  "step": 0.05,
                  "default": 1.0
                },
                {
                  "key": "progressiveBlur",
                  "label": "Progressive blur",
                  "type": "toggle",
                  "default": true,
                  "look": { "enableProgressiveBlur": "true" }
                },
                {
                  "key": "barMaterial",
                  "label": "Bar material",
                  "type": "select",
                  "default": "glass",
                  "options": [
                    { "value": "glass", "label": "Glass", "glass": { "tabs": "true" } },
                    { "value": "dark", "label": "Dark", "look": { "blur": "false" } }
                  ]
                }
              ],
              "pages": [
                {
                  "inSettings": false,
                  "blocks": [
                    { "type": "settings", "title": "Ignored", "keys": ["liquidness"] }
                  ]
                },
                {
                  "inSettings": true,
                  "blocks": [
                    {
                      "type": "settings",
                      "title": "Glass & Blur",
                      "keys": [
                        "liquidness",
                        { "key": "progressiveBlur", "when": "blurEnabled" }
                      ]
                    },
                    {
                      "type": "settings",
                      "title": "Navigation",
                      "keys": ["barMaterial"]
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(root)

        val settings = KryptonModuleManifestParser.parseSettings(root!!)
        assertEquals(3, settings.size)

        val liquidness = settings[0]
        assertEquals("liquidness", liquidness.key)
        assertEquals(KryptonModuleSettingKind.SLIDER, liquidness.kind)
        assertEquals("Glass & Blur", liquidness.group)
        assertEquals(1.0f, liquidness.defaultValue.toFloat(), 0.0001f)
        assertEquals(0f, liquidness.min!!, 0.0001f)
        assertEquals(1f, liquidness.max!!, 0.0001f)
        assertEquals(0.05f, liquidness.step!!, 0.0001f)

        val progBlur = settings[1]
        assertEquals(KryptonModuleSettingKind.TOGGLE, progBlur.kind)
        assertEquals("Glass & Blur", progBlur.group)
        assertEquals("blurEnabled", progBlur.whenCondition)
        assertEquals("true", progBlur.defaultValue)
        assertEquals(mapOf("enableProgressiveBlur" to "true"), progBlur.lookOnTrue)

        val barMaterial = settings[2]
        assertEquals(KryptonModuleSettingKind.SELECT, barMaterial.kind)
        assertEquals("Navigation", barMaterial.group)
        assertEquals(2, barMaterial.options.size)
        assertEquals(mapOf("tabs" to "true"), barMaterial.options[0].glass)
        assertEquals(mapOf("blur" to "false"), barMaterial.options[1].look)
    }

    @Test
    fun resolveModuleVarAndMatchesModuleCondition_handleTokensAndLogic() {
        assertEquals(
            "#2F8FFF",
            KryptonModuleManifestParser.resolveModuleVar("\$accent|#2F8FFF", emptyMap()),
        )
        assertEquals(
            "#2F8FFF",
            KryptonModuleManifestParser.resolveModuleVar("\$accent|#2F8FFF", mapOf("accent" to "   ")),
        )
        assertEquals(
            "#FF5500",
            KryptonModuleManifestParser.resolveModuleVar("\$accent|#2F8FFF", mapOf("accent" to "#FF5500")),
        )
        assertEquals(
            "#AABBCC",
            KryptonModuleManifestParser.resolveModuleVar("#AABBCC", mapOf("accent" to "#FF5500")),
        )

        assertTrue(KryptonModuleManifestParser.matchesModuleCondition("!disableBlur", emptyMap()))
        assertTrue(KryptonModuleManifestParser.matchesModuleCondition("!disableBlur", mapOf("disableBlur" to "false")))
        assertFalse(KryptonModuleManifestParser.matchesModuleCondition("!disableBlur", mapOf("disableBlur" to "true")))
        assertTrue(KryptonModuleManifestParser.matchesModuleCondition("barPlace=floating", mapOf("barPlace" to "floating")))
        assertTrue(KryptonModuleManifestParser.matchesModuleCondition("barPlace=FLOATING", mapOf("barPlace" to "floating")))
        assertFalse(KryptonModuleManifestParser.matchesModuleCondition("barPlace=floating", mapOf("barPlace" to "edge")))
        assertTrue(KryptonModuleManifestParser.matchesModuleCondition("barPlace!=hidden", mapOf("barPlace" to "compact")))
        assertTrue(KryptonModuleManifestParser.matchesModuleCondition(null, emptyMap()))
    }

    @Test
    fun resolveActiveLook_appliesTokensBlurInterpolationAndProgressiveBlurInversion() {
        val baseEntry = KryptonModuleEntry(
            id = "pearmochy",
            name = "Pearmochy",
            version = "1.0.0",
            description = "Liquid glass look",
            category = KryptonModuleCategory.LOOKS,
            enabled = true,
            rawLook = mapOf("enableProgressiveBlur" to "true"),
            rawThemeColors = mapOf("accent" to "\$accent|#2F8FFF"),
            rawThemeSettings = mapOf("corner" to "\$cardCorner|22"),
            glassBlurRangeMin = 26f,
            glassBlurRangeMax = 5f,
            glassBlurByKey = "liquidness",
            settings = listOf(
                KryptonModuleSetting(
                    key = "progressiveBlur",
                    label = "Progressive blur",
                    kind = KryptonModuleSettingKind.TOGGLE,
                    defaultValue = "true",
                    lookOnTrue = mapOf("enableProgressiveBlur" to "true"),
                ),
                KryptonModuleSetting(
                    key = "liquidness",
                    label = "Liquidness",
                    kind = KryptonModuleSettingKind.SLIDER,
                    defaultValue = "1.0",
                    min = 0f,
                    max = 1f,
                ),
            ),
            settingValues = mapOf(
                "accent" to "#FF6B35",
                "cardCorner" to "28",
                "switchOn" to "#34C759",
                "switchShape" to "wide",
                "barMaterial" to "glass",
                "barPlace" to "floating",
                "barLabels" to "selected",
                "liquidness" to "0.5",
                "progressiveBlur" to "false",
            ),
        )

        val resolved = KryptonModuleManifestParser.resolveActiveLook(listOf(baseEntry)) { _, _ -> null }
        assertEquals("pearmochy", resolved.moduleId)
        assertEquals(0xFFFF6B35L, resolved.accentColorArgb)
        assertEquals(28f, resolved.cardCornerDp!!, 0.0001f)
        assertEquals(0xFF34C759L, resolved.switchOnColorArgb)
        assertEquals("wide", resolved.switchShape)
        assertEquals("glass", resolved.barMaterial)
        assertEquals("floating", resolved.barPlace)
        assertEquals("selected", resolved.barLabels)
        assertTrue(resolved.glassEnabled)
        assertEquals(0.5f, resolved.liquidness!!, 0.0001f)
        assertEquals(15.5f, resolved.glassBlurDp!!, 0.0001f)
        assertEquals(false, resolved.progressiveBlur)

        // Verify fallback accent, endpoints of blurRange=[26,5], and progressiveBlur=true.
        val atZero = baseEntry.copy(
            settingValues = mapOf(
                "liquidness" to "0.0",
                "progressiveBlur" to "true",
            ),
        )
        val resolvedZero = KryptonModuleManifestParser.resolveActiveLook(listOf(atZero)) { _, _ -> null }
        assertEquals(0xFF2F8FFFL, resolvedZero.accentColorArgb)
        assertEquals(22f, resolvedZero.cardCornerDp!!, 0.0001f)
        assertEquals(26f, resolvedZero.glassBlurDp!!, 0.0001f)
        assertEquals(true, resolvedZero.progressiveBlur)

        val atOne = atZero.copy(settingValues = mapOf("liquidness" to "1.0"))
        val resolvedOne = KryptonModuleManifestParser.resolveActiveLook(listOf(atOne)) { _, _ -> null }
        assertEquals(5f, resolvedOne.glassBlurDp!!, 0.0001f)
        assertEquals(true, resolvedOne.progressiveBlur)
    }

    @Test
    fun moduleZipGuard_filtersMetadataPathsExtensionsAndZipBombs() {
        assertTrue(ModuleZipGuard.shouldSkipEntryName("__MACOSX/pearmochy/._manifest.json"))
        assertTrue(ModuleZipGuard.shouldSkipEntryName("pearmochy/.DS_Store"))
        assertTrue(ModuleZipGuard.shouldSkipEntryName("Thumbs.db"))
        assertFalse(ModuleZipGuard.shouldSkipEntryName("pearmochy/manifest.json"))

        // Repo-root build.sh is safe as a path during scanning, but blocked from module extraction.
        assertTrue(ModuleZipGuard.isSafePath("build.sh"))
        assertFalse(ModuleZipGuard.isSafeEntryName("build.sh"))

        // Executable scripts / bytecode inside module folder are blocked.
        assertFalse(ModuleZipGuard.isSafeEntryName("pearmochy/build.sh"))
        assertFalse(ModuleZipGuard.isSafeEntryName("pearmochy/classes.dex"))
        assertFalse(ModuleZipGuard.isSafeEntryName("pearmochy/hook.js"))
        assertTrue(ModuleZipGuard.isSafeEntryName("pearmochy/manifest.json"))

        // Path traversal / absolute paths fail both checks.
        assertFalse(ModuleZipGuard.isSafePath("../escape.json"))
        assertFalse(ModuleZipGuard.isSafeEntryName("../escape.json"))
        assertFalse(ModuleZipGuard.isSafePath("/etc/passwd"))
        assertFalse(ModuleZipGuard.isSafeEntryName("/etc/passwd"))
        assertFalse(ModuleZipGuard.isSafePath("C:/Windows/win.ini"))

        // Compression ratio guard.
        assertTrue(ModuleZipGuard.isSuspiciousCompressionRatio(compressedSize = 1_000L, uncompressedSize = 2L * 1024L * 1024L))
        assertFalse(ModuleZipGuard.isSuspiciousCompressionRatio(compressedSize = 50_000L, uncompressedSize = 2L * 1024L * 1024L))
        assertFalse(ModuleZipGuard.isSuspiciousCompressionRatio(compressedSize = 10L, uncompressedSize = 500_000L))
        assertFalse(ModuleZipGuard.isSuspiciousCompressionRatio(compressedSize = 0L, uncompressedSize = 2L * 1024L * 1024L))
    }

    @Test
    fun parseModuleUrl_supportsGitLabCodebergAndModuleJson() {
        assertEquals(
            ParsedModuleUrl.GitLabRepo("group", "my-look", null),
            KryptonModuleManifestParser.parseModuleUrl("https://gitlab.com/group/my-look.git"),
        )
        assertEquals(
            ParsedModuleUrl.GitLabRepo("group/sub", "my-look", "dev"),
            KryptonModuleManifestParser.parseModuleUrl("https://gitlab.com/group/sub/my-look/-/tree/dev"),
        )
        assertEquals(
            ParsedModuleUrl.DirectManifest("https://gitlab.com/group/my-look/-/raw/main/module/manifest.json"),
            KryptonModuleManifestParser.parseModuleUrl("https://gitlab.com/group/my-look/-/blob/main/module/manifest.json"),
        )
        assertEquals(
            ParsedModuleUrl.CodebergRepo("alice", "skin", "main"),
            KryptonModuleManifestParser.parseModuleUrl("https://codeberg.org/alice/skin/src/branch/main"),
        )
        assertEquals(
            ParsedModuleUrl.DirectManifest("https://codeberg.org/alice/skin/raw/branch/main/manifest.json"),
            KryptonModuleManifestParser.parseModuleUrl("https://codeberg.org/alice/skin/src/branch/main/manifest.json"),
        )
        assertEquals(
            ParsedModuleUrl.DirectManifest("https://example.com/module.json"),
            KryptonModuleManifestParser.parseModuleUrl("https://example.com/module.json"),
        )
    }

    @Test
    fun parseResourcesAndInferCategory_workWithoutExplicitCategory() {
        val lyricsMod = KryptonModuleManifestParser.parseJsonObject(
            """{"id":"lrc","name":"Lyrics","resources":["lyrics",{"name":"subtitles"}],"url":"https://example.com"}""",
        )!!
        val lyricsResources = KryptonModuleManifestParser.parseResources(lyricsMod)
        assertEquals(listOf("lyrics", "subtitles"), lyricsResources)
        assertEquals(KryptonModuleCategory.SUBTITLES, KryptonModuleManifestParser.inferCategory(lyricsMod, lyricsResources))

        val sourceMod = KryptonModuleManifestParser.parseJsonObject(
            """{"id":"src","name":"Stream","resources":["search","stream"],"url":"https://example.com"}""",
        )!!
        assertEquals(
            KryptonModuleCategory.SOURCES,
            KryptonModuleManifestParser.inferCategory(sourceMod, KryptonModuleManifestParser.parseResources(sourceMod)),
        )

        val lookMod = KryptonModuleManifestParser.parseJsonObject(
            """{"id":"look","name":"Glass","glass":{"blur":12}}""",
        )!!
        assertEquals(
            KryptonModuleCategory.LOOKS,
            KryptonModuleManifestParser.inferCategory(lookMod, emptyList()),
        )
    }
}
