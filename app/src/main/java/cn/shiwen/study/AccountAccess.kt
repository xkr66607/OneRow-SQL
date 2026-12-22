package cn.shiwen.study

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import cn.shiwen.core.*
import kotlinx.coroutines.*

import kotlinx.serialization.Serializable

// This profile is scoped to a single operation. Never write a session token to the vault or backups.
fun StudyModel.tutorProfile(base:Profile):Profile{
    val seat=studio?:return base
    val link=seat.attachedModel?:return base
    return base.copy(enabled=true,gateway=seat.client.endpoint,token=seat.client.token,modelTarget=link.label)
}
@Composable
internal fun AccountModel(w:StudioWork) {
    val me=w.session.me
    val link=w.session.attachedModel
    if(!me.aiAvailable&&link==null)return
    Panel{
        Label(link?.label?:"用学习账号连接 AI")
        Caption(if(link==null)"无需个人密钥。使用当前学习服务的额度，每次发送前核对原文。连接后本次登录优先使用账号模型。"
            else "上次核对时剩余 "+(link.remaining?.toString()?:"未配置")+" 次。退出登录后，恢复你之前的本机设置。")
        if(link==null)Action("连接账号模型",enabled=!w.busy){
            w.submit{
                val response=Gateway.connect(endpoint,token)
                if(w.vm.studio===w.session)w.session.attachedModel=response.copy(token="")
            }
        } else LightAction("断开账号模型"){w.session.attachedModel=null}
    }
}

@Serializable private data class Recovery(val recovery:String)

@Composable
internal fun ResetLogin(w:StudioWork){
    val foreground=studioVisible()
    var show by remember{mutableStateOf(false)}
    var password by remember{mutableStateOf("")}
    var result by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    var pending by remember{mutableStateOf<Job?>(null)}
    var warning by remember{mutableStateOf("")}
    fun clear(){
        pending?.cancel()
        pending=null
        show=false
        result=""
        password=""
        warning=""
    }
    LaunchedEffect(foreground){if(!foreground)clear()}
    Link("生成登录恢复码"){show=true}
    if(show&&foreground)AlertDialog(onDismissRequest={clear()},containerColor=PaperWhite,
        title={Head("找回登录密码",20)},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Body("单次使用。每次生成会替换旧码。不能解密私人接力稿和学习库。")
            if(result.isNotEmpty()){
                SelectionContainer{Label(result,16,Pine)}
                Caption("请用个人密码管理器保存，关闭或离开页面后会隐藏。不要发给其他人。")
            }else{
                Field(password,{password=it},"核对当前密码",max=128,password=true)
                if(warning.isNotBlank())Body(warning,color=Red)
            }
        }},
        confirmButton={
            if(result.isNotEmpty())Link("已保存并关闭"){clear()}
            else Action("生成新恢复码",enabled=pending==null&&password.trim().length>=12) {
                pending=scope.launch{
                    try{
                        val code=w.client.call<Recovery>("resetCode","password" to password)
                        ensureActive()
                        require(Regex("[A-Za-z0-9_-]{43}").matches(code.recovery))
                        result=code.recovery
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){warning="请核对密码与登录状态。"}
                    finally{password=""
                        pending=null}
                }
            }
        },dismissButton={if(result.isBlank())Link("取消"){clear()}})
}
