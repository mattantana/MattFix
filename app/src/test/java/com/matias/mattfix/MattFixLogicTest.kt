package com.matias.mattfix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MattFixLogicTest {

    @Test
    fun extraiUrlDeTextoCompartilhado() {
        val texto = "Olha esse vídeo https://youtu.be/abc123?si=xyz) muito bom"
        assertEquals("https://youtu.be/abc123?si=xyz", MattFixLogic.extrairUrl(texto))
    }

    @Test
    fun extraiUrlPura() {
        assertEquals(
            "https://www.youtube.com/watch?v=xyz&list=PL123",
            MattFixLogic.extrairUrl("  https://www.youtube.com/watch?v=xyz&list=PL123  ")
        )
    }

    @Test
    fun rejeitaTextoSemLink() {
        assertNull(MattFixLogic.extrairUrl("sem link nenhum"))
        assertNull(MattFixLogic.extrairUrl(""))
        assertNull(MattFixLogic.extrairUrl(null))
        assertNull(MattFixLogic.extrairUrl("ftp://exemplo.com/arquivo"))
    }

    @Test
    fun detectaPlaylist() {
        assertTrue(MattFixLogic.temPlaylist("https://www.youtube.com/watch?v=x&list=PL1"))
        assertFalse(MattFixLogic.temPlaylist("https://youtu.be/abc123"))
    }

    @Test
    fun qualidadesDeAudio() {
        assertEquals("0", MattFixLogic.qualidadeAudio(0))
        assertEquals("5", MattFixLogic.qualidadeAudio(1))
        assertEquals("9", MattFixLogic.qualidadeAudio(2))
        assertEquals("5", MattFixLogic.qualidadeAudio(99))
    }

    @Test
    fun seletoresDeVideo() {
        assertTrue(MattFixLogic.seletorVideo(0).startsWith("bv*[ext=mp4]+ba[ext=m4a]"))
        assertTrue(MattFixLogic.seletorVideo(1).contains("height<=1080"))
        assertTrue(MattFixLogic.seletorVideo(2).contains("height<=720"))
        assertTrue(MattFixLogic.seletorVideo(3).contains("height<=480"))
    }

    @Test
    fun modelosDeNome() {
        assertEquals("%(title)s [%(id)s].%(ext)s", MattFixLogic.modeloNome(false))
        assertTrue(MattFixLogic.modeloNome(true).contains("%(playlist_index)02d"))
    }

    @Test
    fun sanitizaSegmentoDePasta() {
        assertEquals("Minha Playlist 2026", MattFixLogic.sanitizarSegmento("Minha/Playlist: 2026"))
        assertEquals("Playlist", MattFixLogic.sanitizarSegmento("///"))
        assertTrue(MattFixLogic.sanitizarSegmento("a".repeat(200)).length <= 80)
    }

    @Test
    fun nomeUnicoNaoSobrescreve() {
        assertEquals("a.mp3", MattFixLogic.nomeUnico("a.mp3", emptySet()))
        assertEquals("a (1).mp3", MattFixLogic.nomeUnico("a.mp3", setOf("a.mp3")))
        assertEquals(
            "a (2).mp3",
            MattFixLogic.nomeUnico("a.mp3", setOf("a.mp3", "a (1).mp3"))
        )
        assertEquals("semext (1)", MattFixLogic.nomeUnico("semext", setOf("semext")))
    }

    @Test
    fun caminhoRelativoDiretoNaRaizPublica() {
        // Item avulso: direto em Music/Movies, sem subpasta MattFix.
        assertEquals(
            "Music",
            MattFixLogic.caminhoRelativo(MattFixLogic.TipoDownload.AUDIO, null)
        )
        assertEquals(
            "Movies",
            MattFixLogic.caminhoRelativo(MattFixLogic.TipoDownload.VIDEO, null)
        )
        assertEquals(
            "Music",
            MattFixLogic.caminhoRelativo(MattFixLogic.TipoDownload.AUDIO, "  ")
        )
        // Playlist inteira: subpasta própria direto dentro da raiz.
        assertEquals(
            "Music/Minha Playlist",
            MattFixLogic.caminhoRelativo(MattFixLogic.TipoDownload.AUDIO, "Minha Playlist")
        )
        assertEquals(
            "Movies/Minha Playlist",
            MattFixLogic.caminhoRelativo(MattFixLogic.TipoDownload.VIDEO, "Minha/Playlist")
        )
    }

    @Test
    fun selecionaResiduosProtegendoPastaAtiva() {
        val candidatos = listOf("/tmp/a", "/tmp/b", "/tmp/c")
        assertEquals(candidatos, MattFixLogic.selecionarResiduos(candidatos, null))
        assertEquals(
            listOf("/tmp/a", "/tmp/c"),
            MattFixLogic.selecionarResiduos(candidatos, "/tmp/b")
        )
        assertEquals(
            emptyList<String>(),
            MattFixLogic.selecionarResiduos(listOf("/tmp/b"), "/tmp/b")
        )
    }

    @Test
    fun formataBytesEMensagemLimpeza() {
        assertEquals("512 B", MattFixLogic.formatarBytes(512))
        assertEquals("1,0 KB", MattFixLogic.formatarBytes(1024))
        assertEquals("12,3 MB", MattFixLogic.formatarBytes((12.3 * 1024 * 1024).toLong()))
        assertEquals(
            "Limpeza automática: 12,3 MB de resíduos removidos.",
            MattFixLogic.mensagemLimpeza((12.3 * 1024 * 1024).toLong(), 3)
        )
        assertTrue(MattFixLogic.mensagemLimpeza(0, 2).contains("2 resíduo"))
    }

    @Test
    fun formataEta() {
        assertEquals("0:45", MattFixLogic.formatarEta(45))
        assertEquals("1:23", MattFixLogic.formatarEta(83))
        assertEquals("1:02:03", MattFixLogic.formatarEta(3723))
        assertEquals("", MattFixLogic.formatarEta(-1))
    }
}
