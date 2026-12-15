package id.guiltyears

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import id.guiltyears.ui.GuiltyEarsApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vm = ViewModelProvider(this)[PlayerViewModel::class.java]
        setContent { GuiltyEarsApp(vm) }
    }
}
