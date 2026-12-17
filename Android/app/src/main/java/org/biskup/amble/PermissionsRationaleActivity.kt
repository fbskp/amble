package org.biskup.amble

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.biskup.amble.ui.AmbleTheme
import org.biskup.amble.data.tr

/** What Health Connect shows when the user wants to know why Amble asks for its permissions. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AmbleTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp)) {
                        Text(tr("Health Connect"), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            tr("Amble keeps your walks on this phone. Nothing is sent anywhere.") + "\n\n" +
                                tr("Walks are kept in Amble. Allow Health Connect to save them there as well, so other fitness apps can see them."),
                            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
    }
}
