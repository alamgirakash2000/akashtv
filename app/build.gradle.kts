import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.Properties
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val secrets = Properties().apply {
    val f = rootProject.file("secrets/akashtv.env")
    if (f.exists()) f.inputStream().use { load(it) }
}
val signing = Properties().apply {
    val f = rootProject.file("secrets/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun quoted(value: String?): String =
    "\"" + (value ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.akashtv"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.akashtv"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "TMDB_API_KEY", quoted(secrets.getProperty("TMDB_API_KEY")))
        buildConfigField("String", "UPDATE_URL", quoted(secrets.getProperty("UPDATE_URL")))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val store = signing.getProperty("storeFile")
        if (store != null && rootProject.file(store).exists()) {
            create("release") {
                storeFile = rootProject.file(store)
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "/META-INF/*.kotlin_module",
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.tv.material3.ExperimentalTvMaterial3Api",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

tasks.withType<Test>().configureEach {
    systemProperty("akashtv.root", rootDir.absolutePath)
    systemProperty("akashtv.live", providers.gradleProperty("live").getOrElse("false"))
    maxHeapSize = "3g"
    testLogging {
        events("failed", "skipped")
        exceptionFormat = TestExceptionFormat.FULL
    }
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.icons.extended)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.core.ktx)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ffmpeg)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)

    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.okhttp)
    implementation(libs.newpipe.extractor)
    implementation(libs.profileinstaller)
    coreLibraryDesugaring(libs.desugar)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.room.testing)
    testImplementation(libs.work.testing)
}

// Branding: turns the images in branding/ into app resources on every build.
// When a file is missing, a clean placeholder is drawn instead.
abstract class BrandingTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val brandingFiles: ConfigurableFileCollection

    @get:Internal
    abstract val brandingDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    private val navy = Color(0x0B, 0x10, 0x26)
    private val violet = Color(0x6D, 0x4A, 0xFF)
    private val accent = Color(0x38, 0xBD, 0xF8)

    @TaskAction
    fun run() {
        System.setProperty("java.awt.headless", "true")
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val dir = brandingDir.get().asFile
        fun load(name: String): BufferedImage? = File(dir, name).takeIf { it.exists() }?.let { ImageIO.read(it) }

        val icon = load("icon.png") ?: placeholderTile(1024, 1024, words = false)
        mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192).forEach { (d, s) ->
            writePng(scale(toRgb(icon), s, s), File(out, "mipmap-$d/ic_launcher.png"))
        }

        val banner = load("banner.png")?.let { cropTo(toRgb(it), 16, 9) } ?: placeholderTile(1280, 720, words = true)
        mapOf("xhdpi" to 320, "xxhdpi" to 480, "xxxhdpi" to 640).forEach { (d, w) ->
            writePng(scale(banner, w, w * 9 / 16), File(out, "drawable-$d/tv_banner.png"))
        }

        val logo = load("logo.png")?.let { cleanLogo(it) } ?: placeholderLogo()
        val logoH = 220
        writePng(scale(logo, logo.width * logoH / logo.height, logoH), File(out, "drawable-nodpi/brand_logo.png"))

        val splash = load("splash.png")?.let { cropTo(toRgb(it), 16, 9) } ?: placeholderTile(1920, 1080, words = false)
        writeJpg(scale(splash, 1920, 1080), File(out, "drawable-nodpi/brand_splash.jpg"))
    }

    private fun toRgb(src: BufferedImage): BufferedImage {
        val img = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply { color = navy; fillRect(0, 0, src.width, src.height); drawImage(src, 0, 0, null); dispose() }
        return img
    }

    private fun cropTo(src: BufferedImage, rw: Int, rh: Int): BufferedImage {
        val targetH = src.width * rh / rw
        return if (targetH <= src.height) {
            src.getSubimage(0, (src.height - targetH) / 2, src.width, targetH)
        } else {
            val targetW = src.height * rw / rh
            src.getSubimage((src.width - targetW) / 2, 0, targetW, src.height)
        }
    }

    // Step-down scaling keeps edges smooth when shrinking a lot.
    private fun scale(src: BufferedImage, w: Int, h: Int): BufferedImage {
        var img = src
        val type = if (src.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        var cw = src.width
        var ch = src.height
        while (cw / 2 >= w && ch / 2 >= h) {
            cw /= 2; ch /= 2
            img = draw(img, cw, ch, type)
        }
        return draw(img, w, h, type)
    }

    private fun draw(src: BufferedImage, w: Int, h: Int, type: Int): BufferedImage {
        val out = BufferedImage(w, h, type)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(src, 0, 0, w, h, null)
        g.dispose()
        return out
    }

    // The logo export has faint white speckles in its alpha channel. Keep the large solid shapes
    // (letters and the arc), a thin edge around them, and coloured glow. Drop everything else.
    private fun cleanLogo(src: BufferedImage): BufferedImage {
        val w = src.width
        val h = src.height
        val argb = IntArray(w * h)
        src.getRGB(0, 0, w, h, argb, 0, w)
        val solid = BooleanArray(w * h) { (argb[it] ushr 24) >= 240 }
        val label = IntArray(w * h)
        val sizes = ArrayList<Int>().apply { add(0) }
        val queue = IntArray(w * h)
        var next = 0
        for (start in 0 until w * h) {
            if (!solid[start] || label[start] != 0) continue
            next++
            var head = 0
            var tail = 0
            queue[tail++] = start
            label[start] = next
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                if (x > 0 && solid[p - 1] && label[p - 1] == 0) { label[p - 1] = next; queue[tail++] = p - 1 }
                if (x < w - 1 && solid[p + 1] && label[p + 1] == 0) { label[p + 1] = next; queue[tail++] = p + 1 }
                if (y > 0 && solid[p - w] && label[p - w] == 0) { label[p - w] = next; queue[tail++] = p - w }
                if (y < h - 1 && solid[p + w] && label[p + w] == 0) { label[p + w] = next; queue[tail++] = p + w }
            }
            sizes.add(tail)
        }
        val total = sizes.sum().coerceAtLeast(1)
        var keep = BooleanArray(w * h) { label[it] != 0 && sizes[label[it]] >= total * 0.002 }
        repeat(3) {
            val grown = keep.copyOf()
            for (p in 0 until w * h) {
                if (!keep[p]) continue
                val x = p % w
                if (x > 0) grown[p - 1] = true
                if (x < w - 1) grown[p + 1] = true
                if (p >= w) grown[p - w] = true
                if (p < w * (h - 1)) grown[p + w] = true
            }
            keep = grown
        }
        var minX = w; var minY = h; var maxX = 0; var maxY = 0
        for (p in 0 until w * h) {
            val c = argb[p]
            val r = (c shr 16) and 255
            val g = (c shr 8) and 255
            val b = c and 255
            val colourful = maxOf(r, g, b) - minOf(r, g, b) > 60
            val dark = maxOf(r, g, b) < 70
            val visible = (keep[p] || colourful) && !dark
            if (!visible) argb[p] = 0
            if ((argb[p] ushr 24) > 8) {
                val x = p % w
                val y = p / w
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        out.setRGB(0, 0, w, h, argb, 0, w)
        return out.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    private fun placeholderTile(w: Int, h: Int, words: Boolean): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.paint = GradientPaint(0f, 0f, navy, 0f, h.toFloat(), violet)
        g.fillRect(0, 0, w, h)
        g.dispose()
        if (words) {
            val logo = placeholderLogo()
            val lw = w * 7 / 10
            val lh = logo.height * lw / logo.width
            img.createGraphics().apply { drawImage(scale(logo, lw, lh), (w - lw) / 2, (h - lh) / 2, null); dispose() }
        } else if (w == h) {
            val g2 = img.createGraphics()
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2.font = Font(Font.SANS_SERIF, Font.BOLD, h * 6 / 10)
            g2.color = Color.WHITE
            val fm = g2.fontMetrics
            g2.drawString("A", (w - fm.stringWidth("A")) / 2, (h + fm.ascent - fm.descent) / 2)
            g2.dispose()
        }
        return img
    }

    private fun placeholderLogo(): BufferedImage {
        val font = Font(Font.SANS_SERIF, Font.BOLD, 200)
        val probe = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics().apply { this.font = font }
        val fm = probe.fontMetrics
        val a = fm.stringWidth("AKASH")
        val t = fm.stringWidth("TV")
        probe.dispose()
        val img = BufferedImage(a + t + 20, fm.height + 20, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.font = font
        g.color = Color.WHITE
        g.drawString("AKASH", 10, 10 + fm.ascent)
        g.color = accent
        g.drawString("TV", 10 + a, 10 + fm.ascent)
        g.dispose()
        return img
    }

    private fun writePng(img: BufferedImage, file: File) {
        file.parentFile.mkdirs()
        ImageIO.write(img, "png", file)
    }

    private fun writeJpg(img: BufferedImage, file: File) {
        file.parentFile.mkdirs()
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val param = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = 0.88f
        }
        ImageIO.createImageOutputStream(file).use { stream ->
            writer.output = stream
            writer.write(null, IIOImage(img, null, null), param)
        }
        writer.dispose()
    }
}

val brandingTask = tasks.register<BrandingTask>("brandingAssets") {
    val dir = rootProject.layout.projectDirectory.dir("branding")
    brandingDir.set(dir)
    brandingFiles.from(dir.asFileTree.matching { include("*.png") })
    outputDir.set(layout.buildDirectory.dir("generated/branding/res"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(brandingTask, BrandingTask::outputDir)
    }
}
