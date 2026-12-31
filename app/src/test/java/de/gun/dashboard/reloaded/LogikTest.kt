package de.gun.dashboard.reloaded

import de.gun.dashboard.reloaded.logik.*
import de.gun.dashboard.reloaded.daten.*
import kotlinx.serialization.json.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class LogikTest {
    init { java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin")) }

    @Test fun mgrs() {
        assertEquals("33U UU 89918 19699", Koordinaten.nachMgrs(52.516275, 13.377704))
        val g = Koordinaten.ausMgrs("33U UU 89918 19699")!!
        assertEquals(52.5162, g.first, 0.001); assertEquals(13.3777, g.second, 0.001)
        assertEquals(52.5163, Koordinaten.gradLesen("52 30 58.6 N", true)!!, 0.001)
    }
    @Test fun ostern() {
        assertEquals(LocalDate.of(2026, 4, 5), Feiertage.ostersonntag(2026))
        assertEquals(LocalDate.of(2025, 4, 20), Feiertage.ostersonntag(2025))
        assertEquals(LocalDate.of(2026, 11, 18), Feiertage.liste(2026, "SN").first { it.name.startsWith("Buß") }.datum)
        // 20.-24.04.2026 Mo-Fr, kein Feiertag -> 5; 30.03.-10.04.2026 mit Karfreitag/Ostermontag -> 8
        assertEquals(5, Feiertage.arbeitstage(LocalDate.of(2026,4,20), LocalDate.of(2026,4,24), "BW"))
        assertEquals(8, Feiertage.arbeitstage(LocalDate.of(2026,3,30), LocalDate.of(2026,4,10), "BW"))
    }
    @Test fun dtg() {
        val z = Dtg.lesen("101430ZAUG26")!!
        assertEquals("101430ZAUG26", Dtg.bilden(z, true))
    }
    @Test fun duz() {
        // Samstag 26.09.2026 10:00-22:00: ab 13 Uhr Samstag (7h = 420 min)
        val z = DuzRechner.zerlegen("26.09.2026", "10:00", "22:00", "BW")!!
        assertEquals(540, z["samstag"]); assertEquals(720, z["gesamt"])
        // Nacht Mi 22:00 - Do 06:00 = 480 min Nacht
        val n = DuzRechner.zerlegen("23.09.2026", "22:00", "06:00", "BW")!!
        assertEquals(480, n["nacht"])
    }
    @Test fun wiederholung() {
        val s = LocalDateTime.of(2026, 1, 31, 9, 0)
        val v = expandiere(s, s.plusHours(1), false, "FREQ=MONTHLY", s, s.plusMonths(6))
        assertEquals(listOf(1,3,5,7), v.map { it.start.monthValue })
        val w = expandiere(LocalDateTime.of(2026,9,21,8,0), null, false, "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE",
            LocalDateTime.of(2026,9,1,0,0), LocalDateTime.of(2026,10,10,0,0))
        assertEquals(listOf(21,23,5,7), w.map { it.start.dayOfMonth })
        val y = expandiere(LocalDateTime.of(1990,3,14,0,0), null, true, "FREQ=YEARLY",
            LocalDateTime.of(2026,1,1,0,0), LocalDateTime.of(2027,12,31,0,0))
        assertEquals(listOf(2026, 2027), y.map { it.start.year })
        assertEquals("", regelZuWdh(null)); assertEquals("quarterly", regelZuWdh("FREQ=MONTHLY;INTERVAL=3")); assertNull(regelZuWdh("FREQ=WEEKLY;BYDAY=MO"))
    }
    @Test fun zeiten() {
        assertEquals("13:00", zeitNormieren("1300")); assertEquals("09:30", zeitNormieren("930"))
        assertEquals("08:00", zeitNormieren("8")); assertNull(zeitNormieren("25:00"))
        assertEquals("2,5", zahl(2.5)); assertEquals("30", zahl(30.0))
    }
    @Test fun importAltesFormat() {
        val json = """{"app":"Soldaten Dashboard","version":"10.26-beta",
          "ablaufregister":[{"id":"a","art":"Erste Hilfe","gueltigVon":"01.01.2024","dauerWert":"2","dauerEinheit":"J","gueltigBis":"01.01.2026","notiz":""}],
          "urlaub":{"jahresanspruch":24,"zugaenge":[{"id":"z","datum":"01.01.2026","tage":30,"notiz":"x"}],"zeitraeume":[{"id":"u","von":"20.04.2026","bis":"24.04.2026","tage":5,"notiz":"","status":"geplant"}],"geplant":[],"letztesJahr":2026},
          "ueberstunden":{"eintraege":[{"id":"o","datum":"01.02.2026","stunden":-3.5,"notiz":"FvD","geplant":true}]},
          "todos":{"eintraege":[{"id":"t","text":"A","faellig":"","uhrzeit":"","prio":"hoch","notiz":"","anhaenge":[],"erledigt":false,"erstellt":"01.01.2026"}]},
          "kalender":{"quellen":[{"id":"q","name":"Q","farbe":"#5fb4ff","istUrlaub":false,"url":"","aktiv":true,"events":[{"uid":"1","titel":"T","start":"2026-09-23T22:00:00.000Z","end":"2026-09-24T22:00:00.000Z","allDay":true,"rrule":null,"ort":"","beschreibung":""}],"aktualisiert":"01.01.2026"}],"fvdStunden":8,"schriftgroesse":110,"farben":{"5":"#ff0000"},"eigene":[{"id":"e","uid":"u@d","sequence":0,"titel":"X","von":"01.10.2026","bis":"01.10.2026","ganztags":true,"zeitVon":"","zeitBis":"","ort":"","notiz":"","anhaenge":[],"kalenderId":"3","wiederholung":"","nativId":1234,"nativ":true}],"todosImKalender":true},
          "medizin":{"person":{"name":"N","dienstgrad":"HF","einheit":"","geburt":"","alter":null},"igf":[{"id":"i","art":"BFT","datum":"01.01.2026","gueltigBis":"01.01.2027","intervall":"12M","ergebnis":"","notiz":""}],"avu":[],"impfungen":[{"id":"m","art":"Tetanus","datum":"01.01.2020","jahre":10,"gueltigBis":"01.01.2030","dosis":"","notiz":""}],"bft":{"maxSprint":60,"bestSprint":43,"minKlimm":5,"bestKlimm":70,"maxLauf":"6:30","bestLauf":"3:30"}},
          "avz":{"zeitraeume":[{"id":"v","von":"01.01.2026","bis":"10.01.2026","tage":10,"einsatz":"L","stufe":"3","satz":null,"notiz":""}]},
          "widget":{"modus":"hell","deckkraft":70,"aufgaben":true,"tage":3},
          "feiertagsLand":{"land":"BY"},"checklisten":{"listen":[]},"notizen":{"eintraege":[]},"dashboard":{"wetterUrl":"","quelle":"openmeteo","ort":{"name":"Ulm","breite":48.4,"laenge":9.98}}}"""
        val o = JsonFormat.parseToJsonElement(json).jsonObject
        val u = JsonFormat.decodeFromJsonElement(Urlaub.serializer(), o["urlaub"]!!)
        assertEquals(24.0, u.jahresanspruch, 0.0001)
        val k = JsonFormat.decodeFromJsonElement(Kalender.serializer(), o["kalender"]!!)
        assertEquals("1234", k.eigene[0].nativId); assertEquals(110, k.schriftgroesse)
        val m = JsonFormat.decodeFromJsonElement(Medizin.serializer(), o["medizin"]!!)
        assertEquals(10, m.impfungen[0].jahre); assertEquals(IGF_PFLICHT_STANDARD, m.igfPflicht)
        val a = JsonFormat.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(AblaufEintrag.serializer()), o["ablaufregister"]!!)
        assertEquals("2", a[0].dauerWert)
        val av = JsonFormat.decodeFromJsonElement(Avz.serializer(), o["avz"]!!); assertNull(av.zeitraeume[0].satz)
        val ue = JsonFormat.decodeFromJsonElement(Ueberstunden.serializer(), o["ueberstunden"]!!); assertEquals(-3.5, ue.eintraege[0].stunden, 0.0001)
        // Rundreise
        val alles = AppDaten(urlaub = u, kalender = k, medizin = m)
        val text = JsonFormat.encodeToString(AppDaten.serializer(), alles)
        assertEquals(alles, JsonFormat.decodeFromString(AppDaten.serializer(), text))
        // ICS-Termin (ganztägig, alte UTC-Ablage) liegt am 24.09.
        val b = TerminBestand(AppDaten(kalender = k), emptyList(), emptyList(), emptyList())
        val t = terminFenster(b, LocalDate.of(2026,9,20), LocalDate.of(2026,9,30)).filter { it.quelleId == "q" }
        assertEquals(1, t.size); assertEquals(LocalDate.of(2026,9,24), t[0].ersterTag); assertEquals(LocalDate.of(2026,9,24), t[0].letzterTag)
    }
    @Test fun aufgabenWiederholung() {
        val heute = LocalDate.of(2026, 9, 27)
        // monatlich vom 31.01. -> 28.02.; spät erledigt -> nächste ab heute
        assertEquals(LocalDate.of(2026, 2, 28), naechsteFaelligkeit(LocalDate.of(2026, 1, 31), "monatlich", LocalDate.of(2026, 1, 1)))
        assertEquals(LocalDate.of(2026, 10, 15), naechsteFaelligkeit(LocalDate.of(2026, 6, 15), "monatlich", heute))
        // werktags: Fr 25.09. -> Mo 28.09.
        assertEquals(LocalDate.of(2026, 9, 28), naechsteFaelligkeit(LocalDate.of(2026, 9, 25), "werktags", heute))
        assertNull(naechsteFaelligkeit(heute, "", heute))
        val a = Aufgabe("a", "Reisekosten", "15.09.2026", "", "mittel", wiederholung = "monatlich")
        val l = aufgabeUmschalten(listOf(a), "a", heute) { "b" }
        assertEquals(2, l.size)
        assertTrue(l.first { it.id == "a" }.erledigt)
        assertEquals("15.10.2026", l.first { it.id == "b" }.faellig)
        assertFalse(l.first { it.id == "b" }.erledigt)
        // einmalige Aufgabe: nur abhaken, wieder öffnen
        val e = aufgabeUmschalten(listOf(a.copy(wiederholung = "")), "a", heute)
        assertEquals(1, e.size); assertTrue(e[0].erledigt)
        assertFalse(aufgabeUmschalten(e, "a", heute)[0].erledigt)
    }
    @Test fun tagesueberblick() {
        val e = Tagesueberblick()
        val jetzt = LocalDateTime.of(2026, 9, 28, 22, 0) // Montagabend
        // Wecker Di 05:45 -> 05:46
        assertEquals(LocalDateTime.of(2026, 9, 29, 5, 46), naechsterUeberblick(jetzt, e, LocalDateTime.of(2026, 9, 29, 5, 45), null))
        // kein Wecker -> feste Zeit 07:00 am Dienstag
        assertEquals(LocalDateTime.of(2026, 9, 29, 7, 0), naechsterUeberblick(jetzt, e, null, null))
        // Nachtdienst-Wecker 02:30 zählt nicht -> 07:00
        assertEquals(LocalDateTime.of(2026, 9, 29, 7, 0), naechsterUeberblick(jetzt, e, LocalDateTime.of(2026, 9, 29, 2, 30), null))
        // heute schon gezeigt -> morgen
        val frueh = LocalDateTime.of(2026, 9, 28, 6, 0)
        assertEquals(LocalDateTime.of(2026, 9, 29, 7, 0), naechsterUeberblick(frueh, e, null, LocalDate.of(2026, 9, 28)))
        // nur Mo-Fr: Freitagabend -> Montag
        val werktags = e.copy(tage = listOf(1, 2, 3, 4, 5))
        assertEquals(LocalDateTime.of(2026, 10, 5, 7, 0), naechsterUeberblick(LocalDateTime.of(2026, 10, 2, 20, 0), werktags, null, null))
        assertNull(naechsterUeberblick(jetzt, e.copy(an = false), null, null))
    }
    @Test fun kerosin() {
        val p = EINHEITEN.first { it.titel.startsWith("F-34") }
        assertEquals("567", einheitRechnen(p, true, "1000"))   // 1000 lbs ≈ 567 l
        assertEquals("1763,7", einheitRechnen(p, false, "1000")) // 1000 l ≈ 1763,7 lbs
    }
    @Test fun mehrarbeitGeplant() {
        val d = AppDaten(ueberstunden = Ueberstunden(
            listOf(UeberstundenEintrag("a", "01.09.2026", 10.0), UeberstundenEintrag("b", "05.10.2026", -8.0, geplant = true)), 2.0))
        assertEquals(12.0, mehrarbeitSaldo(d), 0.001)
        assertEquals(4.0, mehrarbeitSaldoGeplant(d), 0.001)
    }
    @Test fun verschwundeneTermine() {
        val jahr = LocalDate.now().year
        val tag = "02.10.$jahr"
        val kal = de.gun.dashboard.reloaded.geraet.GeraetKalender("7", "Dienst intern", "x@outlook.de", "Outlook", 0, true)
        val fvd = EigenerTermin(id = "fvd", titel = "FvD", von = tag, zeitVon = "07:00", zeitBis = "11:00", kalenderId = "7", nativId = "100", nativ = true)
        val da = EigenerTermin(id = "da", titel = "Sport", von = tag, zeitVon = "15:00", zeitBis = "16:00", kalenderId = "7", nativId = "200", nativ = true)
        val neuId = EigenerTermin(id = "neu", titel = "Wache", von = tag, ganztags = true, kalenderId = "7", nativId = "300", nativ = true)
        val d = AppDaten(kalender = Kalender(eigene = listOf(fvd, da, neuId)))
        val geraet = listOf(
            de.gun.dashboard.reloaded.geraet.GeraetTermin(200, "7", "Sport", LocalDate.of(jahr, 10, 2).atTime(15, 0), null, false, "", "", null, 0),
            // nach Neusynchronisation andere ID, gleicher Titel und Tag -> gilt als vorhanden
            de.gun.dashboard.reloaded.geraet.GeraetTermin(999, "7", "Wache", LocalDate.of(jahr, 10, 2).atStartOfDay(), null, true, "", "", null, 0),
        )
        val b = TerminBestand(d, listOf(kal), geraet, emptyList())
        assertEquals(setOf("fvd"), fehlendeEigeneIds(b))
        // Der verschwundene FvD wird aus der App-Kopie angezeigt und markiert
        val t = terminFenster(b, LocalDate.of(jahr, 10, 2), LocalDate.of(jahr, 10, 2), false)
        assertTrue(t.any { it.eigenerId == "fvd" && it.fehltImGeraet })
        // vorhandener Termin kommt nur aus dem Gerätekalender, nicht zusätzlich aus der App-Kopie
        assertEquals(1, t.count { it.eigenerId == "da" || it.titel == "Sport" })
        assertFalse(t.any { it.quelleId == "eigene" && it.titel == "Sport" })
        // Ohne eingelesene Kalender: keine Aussage, nichts als fehlend markiert
        assertTrue(fehlendeEigeneIds(TerminBestand(d, emptyList(), emptyList(), emptyList())).isEmpty())
    }
    @Test fun zeitzonen() {
        val sommer = LocalDate.of(2026, 7, 2).atTime(12, 0).atZone(Zeitzonen.DEUTSCHLAND).toInstant()
        assertEquals("UTC+2", Zeitzonen.versatz(Zeitzonen.DEUTSCHLAND, sommer))
        assertEquals("UTC+4:30", Zeitzonen.versatz(ZoneId.of("Asia/Kabul"), sommer))
        assertEquals("UTC−4", Zeitzonen.versatz(ZoneId.of("America/New_York"), sommer))
        assertEquals(LocalDateTime.of(2026, 7, 2, 7, 30),
            Zeitzonen.umrechnen(LocalDateTime.of(2026, 7, 2, 10, 0), ZoneId.of("Asia/Kabul"), Zeitzonen.DEUTSCHLAND))
        assertEquals(Zeitzonen.DEUTSCHLAND, Zeitzonen.zoneOder("Quatsch/Zone"))
        // Eigener Termin in Kabuler Zeit erscheint in deutscher Zeit
        Zeitzonen.modus = "deutschland"
        val kabul = EigenerTermin(id = "k", titel = "Lage", von = "02.07.2026", zeitVon = "10:00", zeitBis = "11:00", zeitzone = "Asia/Kabul")
        val ohne = EigenerTermin(id = "o", titel = "Sport", von = "02.07.2026", zeitVon = "15:00", zeitBis = "16:00")
        val b = TerminBestand(AppDaten(kalender = Kalender(eigene = listOf(kabul, ohne))), emptyList(), emptyList(), emptyList())
        val t = terminFenster(b, LocalDate.of(2026, 7, 2), LocalDate.of(2026, 7, 2), false)
        val k = t.first { it.titel == "Lage" }
        assertEquals(LocalDateTime.of(2026, 7, 2, 7, 30), k.start)
        assertEquals(LocalDateTime.of(2026, 7, 2, 8, 30), k.ende)
        assertEquals("Asia/Kabul", k.zone)
        assertEquals(LocalDateTime.of(2026, 7, 2, 15, 0), t.first { it.titel == "Sport" }.start)
    }
    @Test fun erinnerungZeitzone() {
        val la = ZoneId.of("America/Los_Angeles")
        val neun = LocalTime.of(21, 0)
        val jetzt = LocalDateTime.of(2026, 10, 1, 12, 0)
        fun zeit(t: EigenerTermin, geraet: ZoneId) = terminErinnerungen(t, listOf(15), neun, jetzt, geraet).single().zeit
        // 30.10.2026: Deutschland UTC+1, Los Angeles UTC-7 (8 h Unterschied)
        val laTermin = EigenerTermin(id = "a", titel = "Meeting", von = "30.10.2026", zeitVon = "09:00", zeitBis = "10:00", zeitzone = "America/Los_Angeles")
        // Gerät in Los Angeles: 08:45 Ortszeit; Gerät in Deutschland: 16:45
        assertEquals(LocalDateTime.of(2026, 10, 30, 8, 45), zeit(laTermin, la))
        assertEquals(LocalDateTime.of(2026, 10, 30, 16, 45), zeit(laTermin, Zeitzonen.DEUTSCHLAND))
        // Termin ohne Zone = deutsche Zeit: 17:00 in Deutschland ist 09:00 in Los Angeles
        val deTermin = EigenerTermin(id = "b", titel = "Lage", von = "30.10.2026", zeitVon = "17:00", zeitBis = "18:00")
        assertEquals(LocalDateTime.of(2026, 10, 30, 8, 45), zeit(deTermin, la))
        // Ganztägig: Vortag zur eingestellten Ortszeit
        val gt = EigenerTermin(id = "c", titel = "Urlaub", von = "30.10.2026", ganztags = true)
        assertEquals(LocalDateTime.of(2026, 10, 29, 21, 0), zeit(gt, la))
        val b = terminBeginne(laTermin, emptyList(), jetzt).single()
        val tag = LocalDate.of(2026, 10, 30)
        assertEquals("Beginnt um 17:00 (09:00 " + Zeitzonen.name("America/Los_Angeles") + ")", beginnText(b, tag, Zeitzonen.DEUTSCHLAND))
        assertEquals("Beginnt um 09:00", beginnText(b, tag, la))
        assertEquals("Beginnt am Fr 30.10. um 09:00", beginnText(b, tag.minusDays(1), la))
        assertEquals("Morgen ganztägig", beginnText(terminBeginne(gt, emptyList(), jetzt).single(), tag.minusDays(1)))
    }
    @Test fun erinnerungSerie() {
        val berlin = Zeitzonen.DEUTSCHLAND
        val abend = LocalTime.of(21, 0)
        // Wöchentlich montags seit Januar; der erste Termin liegt lange zurück
        val t = EigenerTermin(id = "s", titel = "Lage", von = "05.01.2026", zeitVon = "09:00", zeitBis = "10:00", wiederholung = "weekly", erinnerungen = listOf(1440, 30))
        val jetzt = LocalDateTime.of(2026, 10, 19, 8, 45) // Montag, die 30-Minuten-Erinnerung (8:30) ist vorbei
        val l = terminErinnerungen(t, listOf(15), abend, jetzt, berlin)
        assertEquals(LocalDateTime.of(2026, 10, 25, 9, 0), l[0].zeit); assertEquals(1440, l[0].minuten)
        // Über die Zeitumstellung am 25.10. bleibt es bei 8:30 Ortszeit
        assertEquals(LocalDateTime.of(2026, 10, 26, 8, 30), l[1].zeit)
        assertEquals(10, l.size) // fünf Wochen zu je zwei Erinnerungen
        assertEquals(l.size, l.map { it.beginn.zeit to it.minuten }.toSet().size)
        // Jahrestermin außerhalb der fünf Wochen: die nächste Erinnerung ist trotzdem geplant
        val j = terminErinnerungen(EigenerTermin(id = "j", von = "01.03.2020", ganztags = true, wiederholung = "yearly"), listOf(15), abend, jetzt, berlin)
        assertEquals(LocalDateTime.of(2027, 2, 28, 21, 0), j.single().zeit)
        // Leer = keine, null = Standard (mehrere)
        assertTrue(terminErinnerungen(t.copy(erinnerungen = emptyList()), listOf(15), abend, jetzt, berlin).isEmpty())
        assertEquals(listOf(1440, 15), erinnerungMinuten(t.copy(erinnerungen = null), false, listOf(15, 1440)))
        // Im Gerätekalender: einzelne gelöschte Termine erinnern nicht, verschobene zur neuen Zeit
        fun g(tag: Int, h: Int): de.gun.dashboard.reloaded.geraet.GeraetTermin {
            val s = LocalDateTime.of(2026, 10, tag, h, 0)
            return de.gun.dashboard.reloaded.geraet.GeraetTermin(7, "1", "Lage", s, s.plusHours(1), false, "", "", "FREQ=WEEKLY",
                s.atZone(berlin).toInstant().toEpochMilli(), zone = "Europe/Berlin")
        }
        val ge = terminErinnerungen(t.copy(nativId = "7", erinnerungen = listOf(30)), listOf(15), abend, jetzt, berlin, listOf(g(12, 9), g(30, 11)))
        assertEquals(listOf(LocalDateTime.of(2026, 10, 30, 10, 30)), ge.map { it.zeit })
    }
    @Test fun erinnerungTexte() {
        assertEquals("Zum Beginn", erinnerungText(0)); assertEquals("30 Min vorher", erinnerungText(30)); assertEquals("2 Std vorher", erinnerungText(120))
        assertEquals("90 Min vorher", erinnerungText(90)); assertEquals("1 Tag vorher", erinnerungText(1440)); assertEquals("2 Wochen vorher", erinnerungText(20160))
        assertEquals("Vortag", erinnerungText(30, true)); assertEquals("Am selben Tag", erinnerungText(0, true)); assertEquals("1 Woche vorher", erinnerungText(10080, true))
        assertEquals("Stabsgebäude", navigationsZiel(" Stabsgebäude ")); assertNull(navigationsZiel("https://meet.example.com/x")); assertNull(navigationsZiel(""))
        // Alte Einstellung (ein Vorlauf) gilt weiter
        assertEquals(listOf(45), JsonFormat.decodeFromString(Benachrichtigungen.serializer(), """{"vorlaufMin":45}""").standard)
        val rund = JsonFormat.decodeFromString(EigenerTermin.serializer(), JsonFormat.encodeToString(EigenerTermin.serializer(), EigenerTermin(id = "x", erinnerungen = emptyList())))
        assertEquals(emptyList<Int>(), rund.erinnerungen)
        assertNull(JsonFormat.decodeFromString(EigenerTermin.serializer(), """{"id":"x"}""").erinnerungen)
    }
    @Test fun geteilterText() {
        assertEquals("Milch holen" to "", geteiltZerlegen("  Milch holen "))
        assertEquals("Einkauf" to "Milch\nBrot", geteiltZerlegen("Einkauf\nMilch\nBrot"))
        assertEquals("Artikel" to "https://example.com", geteiltZerlegen("https://example.com", "Artikel"))
        val lang = "Wort ".repeat(60).trim()
        val (titel, rest) = geteiltZerlegen(lang)
        assertTrue(titel.length <= 102 && titel.endsWith("Wort …")); assertEquals(lang, rest)
    }
    @Test fun verschluesselteSicherung() {
        val text = """{"app":"Soldaten Dashboard","notiz":"äöü ✓"}"""
        val k = Verschluesselung.ableiten("Geheim-äß-1", runden = 10_000)
        val b = Verschluesselung.verschluesseln(text, k)
        assertTrue(Verschluesselung.istVerschluesselt(b)); assertFalse(Verschluesselung.istVerschluesselt(text.toByteArray()))
        assertFalse(b.toString(Charsets.ISO_8859_1).contains("Soldaten"))
        assertEquals(text, Verschluesselung.entschluesseln(b, "Geheim-äß-1"))
        // Zwei Sicherungen desselben Inhalts unterscheiden sich
        assertFalse(b.contentEquals(Verschluesselung.verschluesseln(text, k)))
        assertThrows(Verschluesselung.FalschesPasswort::class.java) { Verschluesselung.entschluesseln(b, "falsch") }
        // Veränderter Kopf (Salz) und veränderter Inhalt fallen auf
        for (i in listOf(15, b.size - 1)) assertThrows(Verschluesselung.FalschesPasswort::class.java) {
            Verschluesselung.entschluesseln(b.copyOf().also { it[i] = (it[i] + 1).toByte() }, "Geheim-äß-1")
        }
    }
    @Test fun autoSicherung() {
        val heute = LocalDate.of(2026, 12, 23)
        val s = SicherungsStand(auto = true, ordner = "content://x")
        assertTrue(AutoSicherung.faellig(s, heute)); assertFalse(AutoSicherung.faellig(s.copy(auto = false), heute))
        assertTrue(AutoSicherung.faellig(s.copy(autoLetzte = "16.12.2026"), heute)); assertFalse(AutoSicherung.faellig(s.copy(autoLetzte = "17.12.2026"), heute))
        val namen = (1..7).map { AutoSicherung.dateiname(LocalDateTime.of(2026, 11, it, 8, 0, 5)) }
        // Nur die ältesten eigenen Dateien, niemals fremde
        assertEquals(namen.take(2).toSet(), AutoSicherung.ueberzaehlige(namen + "Urlaub.pdf" + "SoldatenDashboard_v1.8.1_2026-01-01.json").toSet())
    }
    @Test fun googleAuszug() {
        val d = AppDaten(
            medizin = Medizin(igf = listOf(MedEintrag(id = "i", art = "GEHEIM"))), dokumente = listOf(Dokument(id = "d", art = "GEHEIM")),
            notizen = Notizen(listOf(Notiz("n", "GEHEIM"))), todos = Aufgaben(listOf(Aufgabe("a", "GEHEIM"))),
            kalender = Kalender(eigene = listOf(EigenerTermin(id = "e", titel = "GEHEIM")), quellen = listOf(KalenderQuelle(id = "q", url = "https://GEHEIM"))),
            avz = Avz(listOf(AvzZeitraum(id = "v", einsatz = "GEHEIM"))), sicherung = SicherungsStand(ordner = "GEHEIM"),
            urlaub = Urlaub(24.0, zeitraeume = listOf(UrlaubZeitraum("u", "01.08.2026", "05.08.2026", 5.0, "GEHEIM"))),
            ueberstunden = Ueberstunden(listOf(UeberstundenEintrag("o", "01.08.2026", 2.5, "GEHEIM"))),
            duz = Duz(listOf(DuzDienst("w", "01.08.2026", "18:00", "06:00", "GEHEIM"))),
        )
        val aus = Speicher.googleAuszug(d)
        assertFalse(JsonFormat.encodeToString(AppDaten.serializer(), aus).contains("GEHEIM"))
        assertEquals(5.0, aus.urlaub.zeitraeume.single().tage, 0.0); assertEquals(2.5, aus.ueberstunden.eintraege.single().stunden, 0.0)
        assertEquals("18:00", aus.duz.dienste.single().von)
    }
    @Test fun kachelWidget() {
        val z = listOf(
            de.gun.dashboard.reloaded.widget.WidgetZeile("tag", "Heute, 10. Nov"),
            de.gun.dashboard.reloaded.widget.WidgetZeile("aufgabe", "☐ Tankabrechnung", "08:00", ziel = "todo", aufgabeId = "t1"),
            de.gun.dashboard.reloaded.widget.WidgetZeile("termin", "YouTube Call", "11:00|12:00", ziel = "termin"),
            de.gun.dashboard.reloaded.widget.WidgetZeile("tag", "Morgen, 11. Nov"),
            de.gun.dashboard.reloaded.widget.WidgetZeile("termin", "Urlaub", "", ziel = "termin"),
        )
        val k = de.gun.dashboard.reloaded.widget.KachelWidget.kachelnBilden(z, endzeit = true)
        // „Heute“ ohne Überschrift, „Morgen“ als eigene Zeile
        assertEquals(4, k.size)
        assertEquals(de.gun.dashboard.reloaded.widget.Kachel("08:00", "Tankabrechnung", "todo", "t1"), k[0])
        assertEquals("11:00–12:00", k[1].zeit)
        assertEquals(de.gun.dashboard.reloaded.widget.Kachel("", "Morgen, 11. Nov", "tag"), k[2])
        assertEquals("ganztägig", k[3].zeit)
        assertEquals("11:00", de.gun.dashboard.reloaded.widget.KachelWidget.kachelnBilden(z, endzeit = false)[1].zeit)
    }
    @Test fun wetterWidget() {
        val W = de.gun.dashboard.reloaded.widget.WetterGrossWidget
        assertEquals("openmeteo", W.wetterQuelle("app", "openmeteo", ""))
        assertEquals("meteoblue", W.wetterQuelle("app", "meteoblue", "https://www.meteoblue.com/x"))
        // meteoblue ohne Adresse fällt auf das einfache Wetter zurück
        assertEquals("openmeteo", W.wetterQuelle("meteoblue", "openmeteo", ""))
        assertEquals("openmeteo", W.wetterQuelle("openmeteo", "meteoblue", "https://www.meteoblue.com/x"))
        // klein: nur Kopf; mittel: Stunden; groß: Stunden und Tage
        assertEquals(0 to 0, W.aufteilung(androidx.compose.ui.unit.Dp(180f), androidx.compose.ui.unit.Dp(90f)))
        assertEquals(6 to 0, W.aufteilung(androidx.compose.ui.unit.Dp(330f), androidx.compose.ui.unit.Dp(160f)))
        val gross = W.aufteilung(androidx.compose.ui.unit.Dp(330f), androidx.compose.ui.unit.Dp(320f))
        assertEquals(6, gross.first); assertTrue(gross.second in 5..7)
        assertEquals(620, de.gun.dashboard.reloaded.widget.MeteoblueBild.hoeheNachKuerzen(1000, 38))
        assertEquals(1000, de.gun.dashboard.reloaded.widget.MeteoblueBild.hoeheNachKuerzen(1000, 0))
        assertEquals(100, de.gun.dashboard.reloaded.widget.MeteoblueBild.hoeheNachKuerzen(1000, 99))
    }
    @Test fun uebertragung() {
        assertEquals(3_600_000L, dauerMs("P3600S"))
        assertEquals(5_400_000L, dauerMs("PT1H30M"))
        assertEquals(86_400_000L, dauerMs("P1D"))
        assertEquals(1_209_600_000L, dauerMs("P2W"))
        assertNull(dauerMs("quatsch"))
        assertEquals("P2D", dauerText(2 * 86_400_000L, true))
        assertEquals("P3600S", dauerText(3_600_000L, false))
        val ms = LocalDateTime.of(2026, 10, 2, 7, 0).atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli()
        assertEquals("20261002T050000Z", exdateAnhaengen(null, ms))
        assertEquals("20261001T050000Z,20261002T050000Z", exdateAnhaengen("20261001T050000Z", ms))
        assertEquals("Europe/Berlin;20261001T070000,20261002T070000", exdateAnhaengen("Europe/Berlin;20261001T070000", ms))
        assertEquals(terminSchluessel(" FvD ", 5), terminSchluessel("fvd", 5))
    }
    @Test fun terminLaenge() {
        fun t(von: LocalDateTime, bis: LocalDateTime, ganz: Boolean = false) =
            Termin("q", "Q", 0, "X", "u", start = von, ende = bis, ganztags = ganz)
        // Mo 05.10. – Fr 09.10.2026 ganztägig (Ende exklusiv Sa 00:00): 5 Kalendertage, 5 Arbeitstage
        assertEquals("5 Kalendertage · 5 Arbeitstage", terminDauer(t(LocalDateTime.of(2026, 10, 5, 0, 0), LocalDateTime.of(2026, 10, 10, 0, 0), true), "BW"))
        // Fr 02.10. – Mo 05.10. inkl. Wochenende und 3. Oktober: 4 Kalendertage, 2 Arbeitstage
        assertEquals("4 Kalendertage · 2 Arbeitstage", terminDauer(t(LocalDateTime.of(2026, 10, 2, 0, 0), LocalDateTime.of(2026, 10, 6, 0, 0), true), "BW"))
        assertEquals("1 Kalendertag · 4 Std", terminDauer(t(LocalDateTime.of(2026, 10, 2, 7, 0), LocalDateTime.of(2026, 10, 2, 11, 0)), "BW"))
        assertEquals("1 Kalendertag · 1 Std 30 Min", terminDauer(t(LocalDateTime.of(2026, 10, 2, 7, 0), LocalDateTime.of(2026, 10, 2, 8, 30)), "BW"))
        assertEquals("1 Kalendertag", terminDauer(t(LocalDateTime.of(2026, 10, 2, 0, 0), LocalDateTime.of(2026, 10, 3, 0, 0), true), "BW"))
    }
    @Test fun ics() {
        val t = icsLesen("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:x\r\nSUMMARY:Test\\, eins\r\nDTSTART;VALUE=DATE:20261003\r\nDTEND;VALUE=DATE:20261004\r\nEND:VEVENT\r\nEND:VCALENDAR")
        assertEquals("Test, eins", t[0].titel); assertTrue(t[0].allDay)
    }

    // ---- Widget-Schrift ----
    @Test fun widgetZeilenAlsBildBleibenImSpeicherrahmen() {
        val punkte = 1080L * 2340
        val normal = List(30) { "Besprechung Staffel" }
        assertEquals(30, de.gun.dashboard.reloaded.widget.zeilenAlsBild(normal, 2.8f, 350f, punkte))
        val lang = List(200) { "Sehr langer Titel mit Emoji 🎂 ".repeat(3) }
        val n = de.gun.dashboard.reloaded.widget.zeilenAlsBild(lang, 2.8f, 350f, punkte)
        assertTrue(n in 1..40)
        assertTrue(de.gun.dashboard.reloaded.widget.zeilenAlsBild(List(200) { "x" }, 2.8f, 350f, punkte) <= 120)
    }

    @Test fun widgetErkenntFarbigeZeichen() {
        assertTrue(de.gun.dashboard.reloaded.widget.enthaeltFarbiges("Geburtstag 🎂"))
        assertTrue(!de.gun.dashboard.reloaded.widget.enthaeltFarbiges("Übung · 08:00–16:30 (KW 53) „Test“ …"))
    }

    // ---- Legende im Kalender ----
    @Test fun legendeZeigtHaeufigsteKalenderZuerst() {
        val tag = LocalDate.of(2026, 12, 1).atStartOfDay()
        fun t(id: String, name: String, farbe: Int) = Termin(quelleId = id, quelleName = name, farbe = farbe, titel = "x", uid = "u", start = tag, ende = null, ganztags = true)
        val l = de.gun.dashboard.reloaded.ui.seiten.legende(
            listOf(t("todo", "Aufgabe", 1), t("7", "Haus · Google", 2), t("7", "Haus · Google", 2), t("9", "Dienst · intern", 3), t("9", "Dienst · intern", 3), t("9", "Dienst · intern", 3)))
        assertEquals(listOf("Dienst · intern" to 3, "Haus" to 2, "Aufgaben" to 1), l)
        assertEquals(8, de.gun.dashboard.reloaded.ui.seiten.legende((1..20).map { t("$it", "K$it", it) }).size)
    }
}
