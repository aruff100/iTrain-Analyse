import java.security.MessageDigest
import org.gradle.internal.os.OperatingSystem
import org.gradle.jvm.toolchain.JvmVendorSpec

plugins {
    java
    application
    id("org.javamodularity.moduleplugin") version "2.0.1"
    id("org.openjfx.javafxplugin") version "0.1.0"
    id("org.beryx.jlink") version "4.1.1"
}

group = "com.example"
// Vorschauversionen (Anwender 16.12.2026): Windows installiert eine .msi nur über eine andere, wenn die Version
// höher ist; die vierte Stelle zählt dort nicht. Deshalb bekommt Vorschau N die Version 3.0.N (Gradle-Eigenschaft
// "vorschau", vom Release-Workflow aus dem Tag v…-vorschauN gesetzt). Die fertige Version wird 3.1.0.
val vorschau: String? = providers.gradleProperty("vorschau").orNull?.takeIf { it.matches(Regex("\\d+")) }
version = if (vorschau != null) "3.0.$vorschau" else "3.0.0"
/** Anzeige im Programm (Titelleiste, Über, Berichte): bei Vorschauen mit Zusatz. */
val anzeigeVersion = if (vorschau != null) "$version (Vorschau $vorschau)" else version.toString()

repositories {
    mavenCentral()
}

java {
    toolchain {
        // Wie die Schwesterprojekte: Liberica JDK 25 (BellSoft).
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.BELLSOFT
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.processResources {
    inputs.property("version", anzeigeVersion)
    filesMatching("**/build-info.properties") {
        expand("version" to anzeigeVersion)
    }
    // Bearbeitbare Texte (Uebersetzungen, Hilfe) aus dem Projektordner "texte".
    from("texte") {
        include("*.properties", "*.txt")
        into("com/example/itrain_analyse")
    }
    // Mitgelieferte Prompt-Fassung (dieselben Dateien wie auf dem Webserver),
    // damit das Programm auch ohne Internet beim ersten Start einen Prompt hat.
    from("server/analyse-daten") {
        include("Prompt_*.txt", "Zusatz_*.txt", "Addon_*.txt")
        into("com/example/itrain_analyse")
    }
    from("server/analyse-daten/manifest.properties") {
        rename { "prompt-manifest.properties" }
        into("com/example/itrain_analyse")
    }
    // Prüfkatalog für "Ansichten" > "Prüfkatalog"; entsteht bei jedem Bauen neu aus dem Code (Anwender 04.12.2026).
    dependsOn("pruefKatalog")
    from("server/analyse-daten") {
        include("Pruefkatalog_DE.txt")
        into("com/example/itrain_analyse")
    }
}

// Erzeugt server/analyse-daten/manifest.properties neu (Dateiname und SHA-256 je
// Prompt-Gruppe und Zusatzdatei). Nach jedem Austausch einer Prompt-Datei ausfuehren und dann
// Prompt-Datei UND manifest.properties auf den Webserver laden.
tasks.register("promptManifest") {
    group = "itrain-analyse"
    description = "Erzeugt server/analyse-daten/manifest.properties"
    doLast {
        val dir = file("server/analyse-daten")
        val gruppen = linkedMapOf("DE_NL" to "Prompt_Analyse_DE_NL", "EN_FR_ES_IT" to "Prompt_Analysis_EN_FR_ES_IT",
            "ANFAENGER_DE_NL" to "Prompt_Anfaenger_DE_NL", "ANFAENGER_EN_FR_ES_IT" to "Prompt_Beginners_EN_FR_ES_IT",
            "SIGNALE_DE_NL" to "Zusatz_Signale_DE_NL", "SIGNALE_EN_FR_ES_IT" to "Addon_Signals_EN_FR_ES_IT")
        val sb = StringBuilder("# Prompt-Dateien fuer iTrain-Analyse. Erzeugt von \"gradlew promptManifest\" - nicht von Hand aendern.\n")
        for ((key, praefix) in gruppen) {
            val datei = dir.listFiles { f -> f.name.startsWith(praefix) && f.name.endsWith(".txt") }
                ?.maxWithOrNull(compareBy<java.io.File> { f ->
                    // Neueste Fassung nach der Versionsnummer im Dateinamen, nicht nach dem Dateidatum.
                    Regex("_v([0-9]+)\\.([0-9]+)").find(f.name)?.groupValues?.let { it[1].toInt() * 1000 + it[2].toInt() } ?: -1
                })
                ?: throw GradleException("Keine Datei $praefix*.txt in $dir")
            val md = MessageDigest.getInstance("SHA-256")
            val hex = md.digest(datei.readBytes()).joinToString("") { "%02x".format(it) }
            sb.append("$key.datei=${datei.name}\n$key.sha256=$hex\n")
        }
        file("server/analyse-daten/manifest.properties").writeText(sb.toString())
        println(sb)
    }
}

/*
 * Prüfkatalog der Kurzprüfung (Anwender 04.12.2026): Liste aller Prüfungen, die das Programm ohne KI macht,
 * erzeugt aus Vorpruefung.java (befund(...) und doppelt(...)) und den Diagnose-Arten (DiagnoseText.java, nur
 * Anfänger-Modus). Er liegt neben dem Prompt auf itrainplus.de, damit die KI Prompt und Kurzprüfung vergleichen kann.
 */
tasks.register("pruefKatalog") {
    group = "itrain-analyse"
    description = "Erzeugt server/analyse-daten/Pruefkatalog_DE.txt"
    inputs.files("src/main/java/com/example/itrain_analyse/Vorpruefung.java",
        "src/main/java/com/example/itrain_analyse/DiagnoseText.java", "texte/translations.properties")
    inputs.property("version", project.version.toString())
    outputs.file("server/analyse-daten/Pruefkatalog_DE.txt")
    doLast {
        val quelle = file("src/main/java/com/example/itrain_analyse/Vorpruefung.java").readText()
        val texte = file("texte/translations.properties").readLines()
            .filter { it.contains(".de=") }
            .associate { it.substringBefore(".de=") to it.substringAfter(".de=") }
        // Argumente eines Aufrufs bis zur passenden Klammer, Zeichenketten überspringen
        fun argumente(start: Int): String {
            var tiefe = 1
            var i = start
            var inText = false
            while (tiefe > 0 && i < quelle.length) {
                val c = quelle[i]
                if (c == '"' && quelle[i - 1] != '\\') inText = !inText
                else if (!inText) {
                    if (c == '(') tiefe++ else if (c == ')') tiefe--
                }
                i++
            }
            return quelle.substring(start, i - 1)
        }
        val literal = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
        data class Pruefung(val zeile: Int, val stufe: String, val art: String, val titel: String, val seiten: String)
        val liste = mutableListOf<Pruefung>()
        for (m in Regex("\\b(befund|doppelt)\\(").findAll(quelle)) {
            val args = argumente(m.range.last + 1)
            // Deklarationen und der Aufruf in doppelt(...) selbst (Titel kommt dort aus den Aufrufen von doppelt)
            if (args.trimStart().matches(Regex("^(int |Map<|stufe,).*", RegexOption.DOT_MATCHES_ALL))) continue
            val zeile = quelle.substring(0, m.range.first).count { it == '\n' } + 1
            val teile = args.split(",").map { it.trim() }
            val ersterText = Regex("t\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(args)?.groupValues?.get(1)
                ?.replace("\\\"", "\"") ?: "?"
            val seiten = literal.findAll(args).map { it.groupValues[1] }
                .lastOrNull { it.matches(Regex("^(S\\.|Seite).*")) } ?: ""
            val (stufe, art) = if (m.groupValues[1] == "doppelt") {
                teile[1] to "HINWEIS"
            } else {
                val arten = Regex("Art\\.(\\w+)").findAll(args).map { it.groupValues[1] }.distinct().toList()
                (if (teile[0].matches(Regex("\\d"))) teile[0] else "1/4") to arten.joinToString("/")
            }
            liste += Pruefung(zeile, stufe, art, ersterText, seiten)
        }
        val sb = StringBuilder()
        sb.append("# iTrain-Analyse ${project.version} – Prüfkatalog der Kurzprüfung (ohne KI)\n")
        sb.append("# Erzeugt von \"gradlew pruefKatalog\" aus dem Programmcode – nicht von Hand ändern.\n")
        sb.append("# Zweck: Vergleich mit dem Prompt. Was hier fehlt, prüft nur die KI.\n")
        sb.append("# Modus: F = Fortgeschrittener Modus (Kurzprüfung mit Prüfbericht), A = Einsteiger-Modus (Runden).\n")
        sb.append("# Stufe 0 = Anmerkung, 1–4 = Stufen wie im Prompt; Handbuch = Seiten im PDF-Handbuch iTrain 6.0.\n")
        sb.append("# Einsteiger-Modus: dieselben Prüfungen V.., höchstens drei Punkte je Runde, dazu die Prüfungen D.. aus\n")
        sb.append("# der Diagnose von iTrain (Text, den der Anwender einfügt).\n\n")
        sb.append("Kennung | Stufe | Art | Prüfung | Handbuch | Modus\n")
        liste.forEachIndexed { i, p ->
            sb.append("V%02d | ${p.stufe} | ${p.art} | ${p.titel} | ${p.seiten.ifEmpty { "–" }} | F, A\n".format(i + 1))
        }
        val diag = Regex("^\\s{8}([A-Z_]+)\\(", RegexOption.MULTILINE)
            .findAll(file("src/main/java/com/example/itrain_analyse/DiagnoseText.java").readText())
            .map { it.groupValues[1] }.distinct().toList()
        diag.forEachIndexed { i, a ->
            val titel = texte["diag.${a.lowercase()}.titel"]
                ?: if (a == "SONSTIGE") "Weitere Diagnosemeldungen (erklärt nach Kategorie)" else a
            sb.append("D%02d | – | DIAGNOSE | $titel | – | A\n".format(i + 1))
        }
        file("server/analyse-daten/Pruefkatalog_DE.txt").writeText(sb.toString())
        println("Prüfkatalog: ${liste.size} Prüfungen der Kurzprüfung, ${diag.size} aus der Diagnose")
    }
}

application {
    mainModule.set("com.example.itrain_analyse")
    mainClass.set("com.example.itrain_analyse.Launcher")
}

// JavaFX laedt native Bibliotheken ueber System.load() - seit JDK 24 ohne
// diese Angabe mit Warnung (siehe iTrain-Logistik/build.gradle.kts).
val ENABLE_NATIVE_ACCESS = "--enable-native-access=javafx.graphics"
// Java4Shell (CVE-2026-114938): behoben in Liberica 25.0.5.1, das foojay seit 23.11.2026 liefert; die Startoption
// -XX:-UseBASE64Intrinsics aus 1.5 bis 1.6.1 ist deshalb entfallen.

tasks.named<JavaExec>("run") {
    jvmArgs(ENABLE_NATIVE_ACCESS)
}

javafx {
    version = "25.0.4"
    modules = listOf("javafx.controls", "javafx.media")
}

val junitVersion = "5.12.1"

dependencies {
    // PDF-Handbuch seitenweise in Text umwandeln.
    implementation("org.apache.pdfbox:pdfbox:3.0.5")
    testImplementation("org.junit.jupiter:junit-jupiter:${junitVersion}")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}

jlink {
    imageZip.set(layout.buildDirectory.file("distributions/app-${javafx.platform.classifier}.zip"))
    options.set(listOf("--strip-debug", "--compress", "zip-6", "--no-header-files", "--no-man-pages", "--bind-services"))

    launcher {
        // Muss mit jpackage.imageName uebereinstimmen (siehe iTrain_import_export).
        name = "iTrain-Analyse"
        jvmArgs = listOf(ENABLE_NATIVE_ACCESS)
    }

    jpackage {
        val os = OperatingSystem.current()
        val osLabel = when {
            os.isWindows -> "Windows"
            // Intel-Macs (Runner macos-15-intel) bekommen eine eigene Datei, sonst hätten beide .dmg denselben Namen.
            os.isMacOsX && System.getProperty("os.arch") in listOf("x86_64", "amd64") -> "macOS-Intel"
            os.isMacOsX -> "macOS"
            else -> "Linux"
        }
        imageName = "iTrain-Analyse"
        installerName = "iTrain-Analyse-$osLabel"
        appVersion = project.version.toString()
        vendor = "Andre Ruff"
        jvmArgs = listOf(ENABLE_NATIVE_ACCESS)
        // Programmsymbol (Anwender 03.11.2026), Quelle packaging/icons/icon.svg
        icon = when {
            os.isWindows -> file("packaging/icons/app-icon.ico").path
            os.isMacOsX -> file("packaging/icons/app-icon.icns").path
            else -> file("packaging/icons/app-icon-256.png").path
        }
        installerType = when {
            os.isWindows -> "msi"
            os.isMacOsX -> "dmg"
            else -> "deb"
        }
        if (os.isWindows) {
            installerOptions = listOf("--win-menu", "--win-shortcut", "--win-dir-chooser")
        } else if (os.isLinux) {
            installerOptions = listOf("--linux-shortcut")
        }
    }
}
