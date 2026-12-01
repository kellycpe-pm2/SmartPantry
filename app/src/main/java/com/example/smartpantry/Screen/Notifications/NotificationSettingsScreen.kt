package com.example.smartpantry.Screen.Notifications

import com.example.smartpantry.storage.NotificationRepository

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.example.smartpantry.Screen.CommunityScreen.*
import com.example.smartpantry.model.*
import com.example.smartpantry.core.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun NotificationSettingsScreen(repo:NotificationRepository,onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope();val c=MaterialTheme.colorScheme
 var settings by remember{mutableStateOf(repo.settings())};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf<String?>(null)}
 fun save(key:String,value:JsonPrimitive){if(busy)return;val old=settings;settings=buildJsonObject{old.forEach{(k,v)->put(k,v)};put(key,value)};busy=true;scope.launch{try{settings=repo.call("save_settings",buildJsonObject { put(key,value) });error=null;if(settings.flag("push"))com.example.smartpantry.hardware.NotificationHelper.triggerImmediateCheck(context)}catch(t:Throwable){if(t is CancellationException)throw t;settings=old;error=userMessage(t)+" Your previous settings are kept."}finally{busy=false}}}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){allowed->if(allowed)save("push",JsonPrimitive(true))else error="Notifications are blocked by Android. Enable them in your phone's app settings."}
 LaunchedEffect(Unit){try{settings=repo.call("settings")}catch(t:Throwable){if(t is CancellationException)throw t;error=userMessage(t)}}
 Column(Modifier.fillMaxSize()){
  SmartPantrySectionHeader("Notification settings",true,onBack)
  LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   item{Text("In-app notifications",fontWeight=FontWeight.Bold)}
   items(listOf(Triple("comments","Comments","When someone comments on your recipe"),Triple("likes","Comment likes","When someone likes your comment"),Triple("favourites","Recipe favourites","When someone saves your recipe"),Triple("ratings","Recipe ratings","When someone rates your recipe"),Triple("timers","Cooking timers","Timer history and device alerts"),Triple("pantry","Pantry reminders","Expiry reminders for your own batches"),Triple("sync","Sync issues","When shopping changes cannot be synced"))){(key,label,help)->
    SettingToggle(label,help,settings[key]?.jsonPrimitive?.booleanOrNull?:true,!busy){save(key,JsonPrimitive(it))}
   }
   item{HorizontalDivider();Text("Device notifications",fontWeight=FontWeight.Bold)}
   item{SettingToggle("Enable notifications","Periodic checks on this device; delivery time depends on Android background scheduling",settings.flag("push"),!busy){enabled->
    if(!enabled)save("push",JsonPrimitive(false)) else if(Build.VERSION.SDK_INT>=33 && !NotificationManagerCompat.from(context).areNotificationsEnabled())permission.launch(Manifest.permission.POST_NOTIFICATIONS) else if(!NotificationManagerCompat.from(context).areNotificationsEnabled())error="Enable notifications in your phone's app settings." else save("push",JsonPrimitive(true))
   }}
   item{var expanded by remember{mutableStateOf(false)};Box{OutlinedButton(onClick={expanded=true},enabled=!busy){Text("Expiry reminder: ${settings.long("reminder_days").takeIf{it>0}?:3} days before")};DropdownMenu(expanded,{expanded=false}){listOf(1,2,3,7).forEach{days->DropdownMenuItem(text={Text("$days days before expiry")},onClick={expanded=false;save("reminder_days",JsonPrimitive(days))})}}}}
   item{SettingToggle("Quiet hours","10 pm–8 am (Malaysia time)",settings.flag("quiet"),!busy){save("quiet",JsonPrimitive(it))}}
   item{Text("Notifications remain available in the app when device notifications are off.",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)}
   error?.let{item{Text(it,color=c.error)}}
   if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  }
 }
}
@Composable private fun SettingToggle(label:String,help:String,checked:Boolean,enabled:Boolean,onChange:(Boolean)->Unit){
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
  Column(Modifier.weight(1f)){Text(label,fontWeight=FontWeight.SemiBold);Text(help,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
  Switch(checked,onChange,enabled=enabled)
 }
}
