package com.peppe.atmlive.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProbeExpressive() {
    MaterialExpressiveTheme(motionScheme = MotionScheme.expressive()) {
        LoadingIndicator()
        ContainedLoadingIndicator()
        Box(Modifier.size(40.dp).clip(MaterialShapes.Cookie9Sided.toShape()))
        Box(Modifier.size(40.dp).clip(MaterialShapes.Sunny.toShape()))
        ShortNavigationBar {
            ShortNavigationBarItem(selected = true, onClick = {}, icon = { Text("a") }, label = { Text("b") })
        }
        LargeFlexibleTopAppBar(title = { Text("t") }, subtitle = { Text("s") })
        val st = rememberPullToRefreshState()
        PullToRefreshDefaults.LoadingIndicator(state = st, isRefreshing = false, modifier = Modifier.align(Alignment.TopCenter))
        ToggleButton(checked = true, onCheckedChange = {}, shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()) { Text("x") }
        val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    }
}
