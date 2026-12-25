import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.options.Option
import org.gradle.process.CommandLineArgumentProvider

abstract class WriteNewApp : JavaExec() {

    @get:Internal
    abstract val jebol: DirectoryProperty

    @get:Internal
    @get:Option(option = "folder", description = "The folder to write the app in, new or empty")
    abstract val folder: Property<String>

    @get:Internal
    @get:Option(option = "title", description = "The app's name, taken from the folder's when it is not given")
    abstract val title: Property<String>

    @get:Internal
    @get:Option(option = "id", description = "The app's id, like com.example.notes")
    abstract val identity: Property<String>

    @get:Internal
    @get:Option(option = "desktop", description = "For Linux, Mac and Windows")
    abstract val desktop: Property<Boolean>

    @get:Internal
    @get:Option(option = "linux", description = "For Linux")
    abstract val linux: Property<Boolean>

    @get:Internal
    @get:Option(option = "mac", description = "For a Mac")
    abstract val mac: Property<Boolean>

    @get:Internal
    @get:Option(option = "windows", description = "For Windows")
    abstract val windows: Property<Boolean>

    @get:Internal
    @get:Option(option = "web", description = "For the browser")
    abstract val web: Property<Boolean>

    @get:Internal
    @get:Option(option = "android", description = "For Android")
    abstract val android: Property<Boolean>

    @get:Internal
    @get:Option(option = "ios", description = "For iOS")
    abstract val ios: Property<Boolean>

    init {
        mainClass.set("org.jebol.devtools.NewApp")
        systemProperty("java.awt.headless", "true")
        argumentProviders.add(CommandLineArgumentProvider {
            if (!folder.isPresent) {
                throw GradleException("name the folder to write the app in: ./gradlew newApp --folder ../my-app")
            }
            val root = jebol.get().asFile
            listOf(root.path, root.resolve(folder.get()).path, title.getOrElse(""), identity.getOrElse(""),
                choosePlatforms().joinToString(","))
        })
    }

    private fun choosePlatforms(): List<String> {
        val onDesktop = desktop.getOrElse(false)
        val wanted = linkedMapOf(
            "linux" to (onDesktop || linux.getOrElse(false)),
            "macos" to (onDesktop || mac.getOrElse(false)),
            "windows" to (onDesktop || windows.getOrElse(false)),
            "web" to web.getOrElse(false),
            "android" to android.getOrElse(false),
            "ios" to ios.getOrElse(false),
        )
        val chosen = wanted.filterValues { it }.keys
        return (chosen.ifEmpty { wanted.keys }).toList()
    }
}
