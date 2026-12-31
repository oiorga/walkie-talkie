package walkie.talkie.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import walkie.chat.ChatMessage
import walkie.chat.ChatMessageItem
import walkie.chat.Receiver
import walkie.chat.Sender
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtchat.ChatMessageAbs
import walkie.talkie.api.wtmisc.WTNavigation
import walkie.talkie.WTActivity
import walkie.talkie.ui.nav.WTNavNode
import walkie.talkie.ui.nav.chatTypeToNavScreen
import walkie.talkie.ui.util.BottomBarUi
import walkie.talkie.ui.util.ChatDivider
import walkie.talkie.ui.util.ComposableChatItem
import walkie.talkie.ui.util.LazyChatScreen
import walkie.talkie.ui.util.ScaffoldScreen
import walkie.talkie.ui.util.TopBarBack
import walkie.talkie.ui.util.TopBarUi
import walkie.talkie.viewmodel.UiMessageAction
import walkie.talkie.viewmodel.WTViewModel
import walkie.util.logd
import walkie.util.randomString

val WTActivity.chatUiTheme: WTUiTheme
    get() =
        WTUiTheme(
            topTitle = this.viewModel.chatDiscussionId?.groupName,
            bottomTitle = ""
        )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WTActivity.ChatScreen (navNode: WTNavNode? = null) {
    val tag = "ChatScreen/${randomString(2U)}"
    val chatVModel = this.viewModel
    val navDest: WTNavigation = chatTypeToNavScreen(chatVModel.nextDiscussionId!!.type)

    logd(tag, "$tag Entry 0")

    chatVModel.viewModelUpdate(navDest)

    logd(tag, "$tag Entry 1 triggerUpdate: ${chatVModel.triggerUIUpdate} ")

    ScaffoldScreen(
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(PaddingValues())
        ,
        topBar = { TopBarUi(
            navigationIcon = { TopBarBack(modifier = Modifier, mainVModel = chatVModel) },
            uiTheme = chatUiTheme) },
        bottomBar = { BottomBarUi(chatUiTheme) },
        contentColor = Color.Transparent
    ) {
        logd(tag, "ScaffoldScreen: ${chatVModel.triggerUIUpdate}")

        ChatScreen(
            chatVModel = chatVModel,
            modifier = Modifier
                .fillMaxWidth(1F)
                .consumeWindowInsets(PaddingValues())
                .background(chatUiTheme.bgColor),
            uiTheme = chatUiTheme
        )
    }

    chatVModel.chatDiscussion.read = true
}

@Composable
internal fun WTActivity.ChatBox(
    chatVModel: WTViewModel,
    modifier: Modifier,
    uiTheme: WTUiTheme = chatUiTheme
) {
    val tag = "ChatBox"
    var textInput by remember { mutableStateOf("") }
    val receiver = Receiver(chatVModel.systemNode, chatVModel.chatDiscussionId!!)
    val sender = Sender(node = chatVModel.systemNode)
    var hasFocus by remember { mutableStateOf(false) }

    logd(tag, "ChatBox Entry")

    val message = ChatMessage(
        receiver = receiver,
        sender = sender,
        groupId = chatVModel.chatDiscussionId!!
    )

    OutlinedTextField(
        value = textInput,
        modifier = modifier
            .background(uiTheme.bgColor)
            /*
            .border(
                width = 1.dp,
                color = uiTheme.chatColor,
                shape = RoundedCornerShape(8.dp)
            )
            */
            .windowInsetsPadding(WindowInsets(0, 0, 0, 0))
            .fillMaxWidth()
            .consumeWindowInsets(PaddingValues())
            .imePadding()
            .onFocusChanged { focusState -> hasFocus = focusState.hasFocus },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = uiTheme.chatColor,
            focusedBorderColor = uiTheme.chatColor,
            focusedLabelColor = uiTheme.chatColor,
            unfocusedBorderColor = uiTheme.chatColor,
            unfocusedTextColor = uiTheme.chatColor,
            unfocusedLabelColor = uiTheme.chatColor,
            cursorColor = uiTheme.chatColor),
        shape = RoundedCornerShape(8.dp),
        onValueChange = { input->
            textInput = input
        },
        trailingIcon = {
            if (textInput.isNotEmpty())
                IconButton( onClick = {
                    message.add(ChatMessageItem.Builder().value(textInput).build())
                    chatVModel.processMessage(message, UiMessageAction.Send)
                    textInput = ""
                },
                    colors = IconButtonColors(
                        containerColor = uiTheme.bgColor,
                        contentColor = uiTheme.textColor,
                        disabledContainerColor = uiTheme.bgColor,
                        disabledContentColor = uiTheme.textColor)
                ) {
                    val sendTextIcon: Painter = painterResource(id = uiTheme.sendTextIcon)
                    Icon(
                        painter = sendTextIcon,
                        contentDescription = null,
                        modifier = modifier
                            .scale(.8F)
                            .background(uiTheme.bgColor),
                        tint = uiTheme.textColor
                    )
                }
        },
        label = { Text (
            text = "Message",
            /*
            modifier = modifier
                .background(uiTheme.bgColor)
                .border(
                    width = 1.dp,
                    color = uiTheme.chatColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .wrapContentSize(Alignment.TopStart),
            */
            color = uiTheme.textColor,
            textAlign = TextAlign.Left
        ) }
    )

    logd(tag, "ChatBox Sending: $textInput")
}

@Composable
internal fun WTActivity.ChatItem(
    modifier: Modifier,
    chatVModel: WTViewModel,
    chatMessage: ChatMessageAbs,
    uiTheme: WTUiTheme = chatUiTheme
) {
    val tag = "ChatItem/${randomString(2U)}"
    val isMine: Boolean = chatMessage.sender.node.uid() == chatVModel.systemNode.uid()
    val contentAlign = if (isMine) Alignment.TopEnd else Alignment.TopStart
    val textAlign = if (contentAlign == Alignment.TopEnd) TextAlign.Right else TextAlign.Left

    logd(tag, "ChatItem Entry: from: ${chatMessage.sender.node.uid()} isMine: $isMine")

    /* Force a last non-visible item on the lazy list for auto scroll on new remote messages */
    if (chatMessage.isEmpty()) {
        logd(tag, "$tag 0: Received empty message from: ${chatMessage.sender.node.uid()}")
        ChatDivider(modifier)
        return
    }

    ComposableChatItem(
        chatMessage = chatMessage,
        modifier = modifier,
        uiTheme = uiTheme,
        contentAlign = contentAlign,
        textAlign = textAlign)

    logd(tag, "$tag Exit")
}

@Composable
internal fun WTActivity.ChatScreen(
    modifier: Modifier,
    chatVModel: WTViewModel,
    uiTheme: WTUiTheme = chatUiTheme
    ) {
    val type = chatVModel.chatDiscussion.discussionId.type
    val tag = "WTActivityChat.Screen"
    val navList = mutableListOf<WTNavNode>()

    logd(tag, "Entry:")
    chatVModel.chatDiscussion.forEach {
        if (it.groupId.type == type) {
            val navNode = WTNavNode(
                route = WTNavigation.None,
                /* value = it, */
                preview = { mod ->
                    ChatItem(
                        mod!!,
                        chatVModel,
                        it,
                        uiTheme
                    )
                }
            )
            navList.add(navNode)
        }
    }

    LazyChatScreen(
        modifier = modifier.background(Color.Transparent),
        lazyList = navList,
        chatItemContent = { mod, item ->
            item.Preview(mod)
        },
        inputContent =
        if (type == ChatGroupType.LocalDebug) null
        else { mod ->
            ChatBox(
                modifier = mod
                    .wrapContentSize()
                    .fillMaxWidth()
                ,
                chatVModel = chatVModel,
                uiTheme = uiTheme
            )
        }
    )
}
