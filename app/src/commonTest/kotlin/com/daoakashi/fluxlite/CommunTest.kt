package com.daoakashi.fluxlite

import com.daoakashi.fluxlite.net.AdresseRelais
import com.daoakashi.fluxlite.net.CleServeur
import com.daoakashi.fluxlite.net.DecoupeMjpeg
import com.daoakashi.fluxlite.net.Sha256
import com.daoakashi.fluxlite.ui.lireLienAppairage
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests du code commun (lancés sur la JVM ; le même code tourne sur iOS). */
@OptIn(ExperimentalEncodingApi::class)
class CommunTest {
    private fun hex(o: ByteArray) = o.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    @Test
    fun sha256() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(Sha256.hacher(ByteArray(0))))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(Sha256.hacher("abc".encodeToByteArray())))
        assertEquals("248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            hex(Sha256.hacher("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray())))
        // Taille qui tombe juste sur la limite d'un bloc (55, 56, 64 octets)
        assertEquals("9f4390f8d30c2dd92ec9f095b65e2b9ae9b0a925a5258e241c9f1e910f734318", hex(Sha256.hacher(ByteArray(55) { 0x61 })))
        assertEquals("b35439a4ac6f0948b6d6f9e3c6af0f5f590ce20f1bde7090ef7970686ec6738a", hex(Sha256.hacher(ByteArray(56) { 0x61 })))
        assertEquals("ffe054fe7ae0cb6dc65c3af9b61d5209f439851db43d0ba5997337df154668eb", hex(Sha256.hacher(ByteArray(64) { 0x61 })))
    }

    @Test
    fun cleDepuisCertificat() {
        assertEquals("CMNNRYJHPZSY3C64M3JF1ZEZFH9BR4XJ", CleServeur.depuisCertificatDer(Base64.decode("MIIBOTCB36ADAgECAhRyoX54OAey3WOT+0Zu4mvT3CREfzAKBggqhkjOPQQDAjAPMQ0wCwYDVQQDDARGbHV4MB4XDTI2MDEwMTAwMDAwMFoXDTM2MDEwMTAwMDAwMFowDzENMAsGA1UEAwwERmx1eDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABBUmMBVxhfYWFLTh6rFBSSvjOamqxUpAO7h2PvMtaTJH8tNAIZSSJ+h2bO62fPDWVw49qhmxxyZLC+A6XGMFQXijGTAXMBUGA1UdEQQOMAyCCmZsdXgubG9jYWwwCgYIKoZIzj0EAwIDSQAwRgIhANlihrDOz+9eN4EpwYFsHOqYUACJBq+eNYE23btgOTkzAiEAjxIVcbQe739FhsZWXwa2M6NScbRxW7vXMLLX73hSY8c=")), "ec")
        assertEquals("53QNH38RRFNPNG54MCS41PM9JMS0NRCG", CleServeur.depuisCertificatDer(Base64.decode("MIICxTCCAa2gAwIBAgIUPhR+t98lYZeSBBW02p7OhTFTU+wwDQYJKoZIhvcNAQELBQAwDzENMAsGA1UEAwwERmx1eDAeFw0yNjAxMDEwMDAwMDBaFw0zNjAxMDEwMDAwMDBaMA8xDTALBgNVBAMMBEZsdXgwggEiMA0GCSqGSIb3DQEBAQUAA4IBDwAwggEKAoIBAQDi5Y/jYKyVXLby04bxeE0Dqds/p7VBoAgNfDOzqmJ2JG5O/2CGOGsE8JLbrebCkNxbD8xunCbTUQjhyci/DW87AoiAG/9ZFR/5dz5sdFNSv1HkHXK82VW11bIY8KV+3mTXcHlQdluxChI+qmz47uek2ZiOFCLaFzT6kBq2LSoisKnOrDeqlsZXiFvxBKZUVSiNEBzyobQnc3AOpRYy9Sq+62njcV+hVsU+z8Nj2B63y/s9TGzVrws49zBgZMKUCCj3Yydv4a0O4rnRoVZSxtkrqEcg9ygZAEG1Qrv/SR6APWiUFnlhnoMp20FQr/3TUiKZAZZJtaqi6D4/BU4A7v8bAgMBAAGjGTAXMBUGA1UdEQQOMAyCCmZsdXgubG9jYWwwDQYJKoZIhvcNAQELBQADggEBACtZHqJSD5m3Ta2ryr3kQ1orgW2EvZtY7+t31394PSmkZK4EF7j06dfbchnZszSJnGvVAD0V9R62KnEuUDSd5b+gOpH00QbPt9+J+hOafxNXLxSPspzt4UOqvfrF7Kk9L9k8J5VqQmOGrkFqht0Jek+xmLyG06aHxMcVQJZxYcpdpCEwf0sbNqpijsGuPUE0YBYPfOAsja/jP8PAGQkx3R0Xeq3e3HvSt7abY3bqGDuwwtTHX5H4ojdJsF15DKGNe/sjpVELgDafD5dCdUYQwIpMWrStwEEW3qihregcxiEpGeOzLHTCwQAeuH9HMwegeZBay8N62dr6hpHIO1qo3LU=")), "rsa")
        assertNull(CleServeur.depuisCertificatDer(ByteArray(10)))
    }

    @Test
    fun mjpeg() {
        val img1 = ByteArray(300) { it.toByte() }
        val img2 = ByteArray(5000) { (it * 7).toByte() }
        fun partie(o: ByteArray, p: Int) = "--fluxlite\r\nContent-Type: image/jpeg\r\nContent-Length: ${o.size}\r\nX-Personnes: $p\r\n\r\n".encodeToByteArray() + o + "\r\n".encodeToByteArray()
        val tout = partie(img1, 2) + partie(img2, 0) + partie(img1, 5)
        for (taille in listOf(1, 7, 64, 1000, tout.size)) {
            val d = DecoupeMjpeg()
            val images = tout.toList().chunked(taille).flatMap { d.ajouter(it.toByteArray()) }
            assertEquals(3, images.size, "morceaux de $taille")
            assertEquals(img1.toList(), images[0].jpeg.toList())
            assertEquals(img2.toList(), images[1].jpeg.toList())
            assertEquals(listOf(2, 0, 5), images.map { it.personnes })
        }
    }

    @Test
    fun relais() {
        assertEquals("wss://flux-central.flux-dms.workers.dev", AdresseRelais.lire("wss://flux-central.flux-dms.workers.dev/")!!.toString())
        assertEquals(AdresseRelais("relais.be", 8443), AdresseRelais.lire("relais.be:8443"))
        assertEquals(AdresseRelais("2001:db8::1", 443), AdresseRelais.lire("[2001:db8::1]:443"))
        assertEquals("[2001:db8::1]", AdresseRelais.lire("[2001:db8::1]")!!.toString())
        assertEquals(AdresseRelais("h", 80, ws = true, tls = false), AdresseRelais.lire("ws://h"))
        assertNull(AdresseRelais.lire(""))
        assertNull(AdresseRelais.lire("h:99999"))
        assertNull(AdresseRelais.lire("h ôte"))
    }

    @Test
    fun lienAppairage() {
        val a = lireLienAppairage("fluxlite://appairer?h=192.168.1.20,flux.local&p=47810&k=cmnn-ryjh-pzsy-3c64-m3jf-1zez-fh9b-r4xj&n=Magasin%20Nord&r=wss%3A%2F%2Fr.be")!!
        assertEquals(listOf("192.168.1.20", "flux.local"), a.hotes)
        assertEquals(47810, a.port)
        assertEquals("CMNNRYJHPZSY3C64M3JF1ZEZFH9BR4XJ", a.cle)
        assertEquals("Magasin Nord", a.nom)
        assertEquals("wss://r.be", a.relais)
        assertNull(lireLienAppairage("https://exemple.be"))
        assertNull(lireLienAppairage("fluxlite://appairer?h=x&k=court"))
    }

    @Test
    fun formats() {
        assertEquals("12,3", decimal(12.345, 1))
        assertEquals("13", decimal(12.5, 0))
        assertEquals("0,05", decimal(0.05, 2))
    }
}
