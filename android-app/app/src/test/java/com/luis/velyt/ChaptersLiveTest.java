package com.luis.velyt;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertTrue;

/** Comprueba, contra YouTube real, que la búsqueda y la lectura de secciones siguen funcionando. */
public class ChaptersLiveTest {
    @Test
    public void youtubeReal() throws Exception {
        String base = "https://www.youtube.com";
        int conSecciones = 0, ubicados = 0, revisados = 0;
        for (String q : new String[]{"curso completo de excel capitulos", "tutorial completo"}) {
            List<Chapters.Video> vs = Chapters.searchVideos(Chapters.get(base + "/results?search_query=" + java.net.URLEncoder.encode(q, "UTF-8")));
            System.out.println("BUSQUEDA '" + q + "': " + vs.size() + " videos");
            for (Chapters.Video v : vs) {
                if (v.secs < 600 || revisados >= 8) continue;
                revisados++;
                Chapters.Result r = Chapters.fetch(base, null, v.title, null, v.secs * 1000);
                if (!v.id.equals(r.videoId)) System.out.println("   diag:" + r.diag);
                boolean ok = v.id.equals(r.videoId);
                if (ok) ubicados++;
                if (!r.items.isEmpty()) conSecciones++;
                System.out.println("VIDEO " + v.id + " (" + v.secs + " s) ubicado=" + ok + " secciones=" + r.items.size()
                        + " fuente=" + r.source + (r.error != null ? " error=" + r.error : "")
                        + (r.items.isEmpty() ? "" : " primera='" + r.items.get(0).title + "' segunda='" + r.items.get(1).title
                        + "'@" + r.items.get(1).startMs));
            }
        }
        // Unidades de la comparación de títulos
        System.out.println("SIM " + Chapters.similarity("Modo Oscuro Adaptativo en Safari 🔥 | iOS 27.3", "modo oscuro adaptativo en safari ios 27 3"));
        System.out.println("RESUMEN revisados=" + revisados + " ubicados=" + ubicados + " con_secciones=" + conSecciones);
        assertTrue("ningún video ubicado", ubicados > 0);
        assertTrue("ningún video con secciones", conSecciones > 0);
    }
}
