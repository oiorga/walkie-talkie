package walkie.talkie.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import walkie.talkie.api.wtmisc.WTNavigation
import walkie.talkie.WTActivity
import walkie.talkie.ui.nav.WTNavNode
import walkie.talkie.ui.util.BottomBarUi
import walkie.talkie.ui.util.DropDownMenu
import walkie.talkie.ui.util.ScaffoldScreen
import walkie.talkie.ui.util.TopBarBack
import walkie.talkie.ui.util.TopBarUi
import walkie.talkie.viewmodel.WTViewModel
import walkie.util.logd
import walkie.util.randomString

@Composable
internal fun WTActivity.MainScreenTopBarActionMenu(
    modifier: Modifier,
    mainVModel: WTViewModel,
    wtUITheme: WTUiTheme = WTUiTheme()
) {
    val tag = "MainScreenTopBarAction/${randomString(2U)}"
    logd(tag, "Entry")
    val menuList = mutableListOf<WTNavNode>()

    menuList.add(
        WTNavNode(
            route = WTNavigation.TextInfo,
            onClick = {
                mainVModel.textInfoId = "Help"
                mainVModel.switchToScreen(WTNavigation.TextInfo)
                      },
            value = "Help",
            preview = { mod ->
                MenuItemInfo(entryId = "Help",  mod!!, mainVModel, wtUITheme, )
            },
            /* navController = mainVModel.navGraph.navController */
        )
    )

    menuList.add(
        WTNavNode(
            route = WTNavigation.TextInfo,
            /*
            onClick = {
                mainVModel.textInfoId = "About"
                mainVModel.switchToScreen(WTNavigation.TextInfo)
                      },
            */
            value = "About",
            preview = { mod ->
                MenuItemInfo(entryId = "About", mod!!, mainVModel, wtUITheme)
            },
            /* navController = mainVModel.navGraph.navController */
        )
    )

    DropDownMenu(modifier, menuList) { menuItem, mod ->
        menuItem.Preview(mod)
    }
}

@Composable
internal fun WTActivity.MenuItemInfo(
    entryId: String,
    modifier: Modifier,
    mainVModel: WTViewModel,
    wtUITheme: WTUiTheme = WTUiTheme(),
    onClick: (() -> Unit)? = null
) {
    val mod =
        if (null != onClick) modifier.clickable { onClick() }
        else modifier.clickable {
            if (null !== wtHub.customComposables[entryId]) {
                mainVModel.textInfoId = entryId
                mainVModel.switchToScreen(WTNavigation.TextInfo)
            }
        }

    Text("$entryId       ",
        modifier = mod
            .wrapContentSize()
            .fillMaxWidth(1F)
            .padding(wtUITheme.horizontalTextPadding, wtUITheme.verticalTextPadding)
            .background(wtUITheme.topBgColor, RoundedCornerShape(4.dp, 4.dp, 4.dp, 4.dp)),
        color = wtUITheme.textColor,
        fontSize = wtUITheme.menuItemSize
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WTActivity.MenuTextInfo() {
    val tag = "WTActivityMenuItem"
    val mainVModel = this.wtVModel

    mainVModel.wtViewModelUpdate(WTNavigation.TextInfo)

    ScaffoldScreen (
        modifier = Modifier
            .fillMaxSize(1F)
            .background(color = WTMenuUITheme.bgColor)
        ,
        topBar = {
            TopBarUi(
                navigationIcon = { TopBarBack(modifier = Modifier, mainVModel = mainVModel) },
                wtUITheme = WTMenuUITheme
            )
        },
        bottomBar = { BottomBarUi(WTMenuUITheme) },
        containerColor = WTMenuUITheme.bgColor
    ) {
        wtHub.customComposables[mainVModel.textInfoId]?.invoke(Modifier, WTUiTheme())
    }
}
