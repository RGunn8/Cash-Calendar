import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.rgunn.lunchcashflow.MainView

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "Lunch Cash Flow") {
        MainView()
    }
}
