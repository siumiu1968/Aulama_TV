package top.yogiczy.mytv.tv.account

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class AulamaAccountResponseParserTest {
    @Test
    fun backupPlanUsesAnIndependentConnectionWithTheOriginalTrustPolicy() {
        val primary = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .addInterceptor { chain -> chain.proceed(chain.request()) }.build()
        val backup = StrictAulamaHttpClient.forBackupPlan(primary)
        assertNotSame(primary.connectionPool, backup.connectionPool)
        assertSame(primary.dns, backup.dns)
        assertSame(primary.sslSocketFactory, backup.sslSocketFactory)
        assertSame(primary.hostnameVerifier, backup.hostnameVerifier)
        assertEquals(primary.interceptors, backup.interceptors)
        assertEquals(primary.followRedirects, backup.followRedirects)
        assertEquals(primary.followSslRedirects, backup.followSslRedirects)
    }

    private fun profile(fields: String): AulamaAccountProfile =
        (AulamaAccountResponseParser.parseProfile(
            200, """{"uid":"unit",$fields}""",
        ) as ProfileParseResult.Success).profile

    @Test
    fun avatarMatchesTheActivePlanAndIsIndependentOfRelayPermission() {
        val rows = mapOf(
            "free" to null, "unexpected" to null, "pro_x1" to AvatarTier.PRO,
            "pro_x2" to AvatarTier.PRO_X2, "pro_x5" to AvatarTier.PRO_X5, "max" to AvatarTier.MAX,
        )
        for ((plan, expected) in rows) {
            val account = profile(""""policy":{"plan":"$plan"}""")
            assertEquals(expected, account.avatarTier)
            assertTrue(!account.isSuperAdmin)
        }
        assertEquals(AvatarTier.PRO_X2, profile(""""plan_label":"Pro ×2"""").avatarTier)
        assertEquals(AvatarTier.SUPER_ADMIN,
            profile(""""plan":"free","is_super_admin":true""").avatarTier)
        assertEquals(null, profile(""""plan":"free"""").copy(role = "premium").avatarTier)
        assertEquals(AvatarTier.PRO, profile(""""plan":null""").copy(role = "premium").avatarTier)
    }

    @Test
    fun firstRecognisedPlanTakesPriorityOverLegacyRoleAndFlags() {
        val pro = profile(""""role":"premium","plan":"unknown","policy":{"plan":"pro_x5"},"plan_label":"Max"""")
        assertEquals(AvatarTier.PRO_X5, pro.avatarTier)
        assertEquals("Pro ×5", pro.roleLabel)
        assertEquals(AvatarTier.PRO_X2,
            profile(""""role":"admin","plan":"pro_x2","policy":{"plan":"free"}""").avatarTier)
        assertEquals("Max", profile(""""role":"admin"""").roleLabel)
        assertEquals(AvatarTier.MAX, profile(""""is_admin":true""").avatarTier)
        assertEquals(null, profile(""""isSuperAdmin":"true","isAdmin":"true"""").avatarTier)
        assertEquals(null, profile(""""role":"free","is_admin":true""").avatarTier)
        assertEquals(AvatarTier.PRO, profile(""""role":"premium","plan":"unknown"""").avatarTier)
        assertEquals(AvatarTier.MAX,
            profile(""""role":"premium","plan_label":"unknown","policy":{"plan_label":"Max"}""").avatarTier)
    }

    @Test
    fun displayOnlySuperAdminFieldsNeverGrantRelayAccess() {
        for (fields in listOf(""""plan_label":"Super Admin"""", """"isSuperAdmin":true,"plan":"free"""")) {
            val account = profile(fields)
            assertEquals(AvatarTier.SUPER_ADMIN, account.avatarTier)
            assertTrue(!account.isSuperAdmin)
            assertEquals("free", account.role)
        }
    }

    @Test
    fun accountPhotoSupportsTheExistingIdentityFormatsAndRejectsLocalFiles() {
        assertEquals("https://aulama.org/p.png", profile(""""photo_url":"/p.png"""").photoUrl)
        assertEquals("https://example.org/u", profile(""""avatar_url":"//example.org/u"""").photoUrl)
        assertEquals("data:image/png;base64,YWJj",
            profile(""""picture":"data:image/png;base64,YWJj"""").photoUrl)
        assertEquals("data:image/webp;BASE64,YWJj",
            profile(""""photo_url":"data:image/webp;BASE64,YWJj"""").photoUrl)
        assertEquals(null, profile(""""photo_url":"file:///storage/user.jpg"""").photoUrl)
        assertEquals(null, profile(""""photo_url":null""").photoUrl)
    }

    @Test
    fun `account dns prefers ipv4 and retains ipv6 fallback`() {
        val ipv6 = InetAddress.getByName("2001:db8::1")
        val ipv4 = InetAddress.getByName("192.0.2.1")

        assertEquals(listOf(ipv4, ipv6), AulamaDnsPolicy.ipv4First(listOf(ipv6, ipv4)))
    }

    @Test
    fun `account dns tries direct origin before system fallbacks`() {
        val ipv6 = InetAddress.getByName("2001:db8::1")
        val ipv4 = InetAddress.getByName("192.0.2.1")

        val result = AulamaDnsPolicy.forHost("aulama.org", listOf(ipv6, ipv4))

        assertEquals("138.2.40.170", result.first().hostAddress)
        assertEquals(listOf(ipv4, ipv6), result.drop(1))
    }

    @Test
    fun `valid start response is accepted`() {
        val result = AulamaAccountResponseParser.parseDeviceStart(
            200,
            """
                {
                  "device_code":"device-secret",
                  "user_code":"ABCD-EFGH",
                  "verification_uri":"https://aulama.org/iptv/pair/",
                  "verification_uri_complete":"https://aulama.org/iptv/pair/?code=ABCD-EFGH",
                  "expires_in":600,
                  "interval":5
                }
            """.trimIndent(),
        )

        assertTrue(result is DeviceStartParseResult.Success)
        val response = (result as DeviceStartParseResult.Success).response
        assertEquals("ABCD-EFGH", response.userCode)
        assertEquals(600L, response.expiresInSeconds)
        assertEquals(5L, response.intervalSeconds)
    }

    @Test
    fun `start response rejects qr outside trusted origin`() {
        val result = AulamaAccountResponseParser.parseDeviceStart(
            200,
            """
                {
                  "device_code":"device-secret",
                  "user_code":"ABCD-EFGH",
                  "verification_uri":"https://aulama.org/iptv/pair/",
                  "verification_uri_complete":"https://evil.example/pair?code=ABCD-EFGH",
                  "expires_in":600,
                  "interval":5
                }
            """.trimIndent(),
        )

        assertEquals(DeviceStartParseResult.InvalidResponse, result)
    }

    @Test
    fun `start response rejects nonstandard qr https port`() {
        val result = AulamaAccountResponseParser.parseDeviceStart(
            200,
            """
                {
                  "device_code":"device-secret",
                  "user_code":"ABCD-EFGH",
                  "verification_uri":"https://aulama.org/iptv/pair/",
                  "verification_uri_complete":"https://aulama.org:8443/iptv/pair/?code=ABCD-EFGH",
                  "expires_in":600,
                  "interval":5
                }
            """.trimIndent(),
        )

        assertEquals(DeviceStartParseResult.InvalidResponse, result)
    }

    @Test
    fun `token response classifies pending slow down and expiry`() {
        assertEquals(
            DeviceTokenPollResult.AuthorizationPending,
            AulamaAccountResponseParser.parseDeviceToken(
                400,
                """{"error":"authorization_pending"}""",
            ),
        )
        assertEquals(
            DeviceTokenPollResult.SlowDown,
            AulamaAccountResponseParser.parseDeviceToken(
                400,
                """{"error":"slow_down"}""",
            ),
        )
        assertEquals(
            DeviceTokenPollResult.ExpiredToken,
            AulamaAccountResponseParser.parseDeviceToken(
                400,
                """{"error":"expired_token"}""",
            ),
        )
    }

    @Test
    fun `token response requires both tokens and expiry`() {
        val missingRefresh = AulamaAccountResponseParser.parseDeviceToken(
            200,
            """{"access_token":"access","expires_in":900}""",
        )
        assertEquals(DeviceTokenPollResult.InvalidResponse, missingRefresh)

        val success = AulamaAccountResponseParser.parseDeviceToken(
            200,
            """{"access_token":"access","refresh_token":"refresh","expires_in":900}""",
        )
        assertTrue(success is DeviceTokenPollResult.Authorized)
        assertEquals(
            900L,
            (success as DeviceTokenPollResult.Authorized).tokens.expiresInSeconds,
        )
    }

    @Test
    fun `profile derives highest administrator role from server response`() {
        val result = AulamaAccountResponseParser.parseProfile(
            200,
            """
                {
                  "uid":"user-1",
                  "email":"owner@example.com",
                  "display_name":"Owner",
                  "role":"free",
                  "is_super_admin":true
                }
            """.trimIndent(),
        )

        assertTrue(result is ProfileParseResult.Success)
        val profile = (result as ProfileParseResult.Success).profile
        assertTrue(profile.isSuperAdmin)
        assertEquals("最高管理員", profile.roleLabel)
    }
}
