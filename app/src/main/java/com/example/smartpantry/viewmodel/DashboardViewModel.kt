package com.example.smartpantry.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.storage.remote.CommunityRepository
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.core.feedbackFailure
import com.example.smartpantry.core.isDeviceOffline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*

internal class DashboardViewModel(app:Application):AndroidViewModel(app) {
 private val repo=CommunityRepository()
 private val _data=MutableStateFlow<JsonObject>(buildJsonObject{});val data=_data.asStateFlow()
 private val _logs=MutableStateFlow<JsonObject>(buildJsonObject{});val logs=_logs.asStateFlow()
 private val _loading=MutableStateFlow(false);val loading=_loading.asStateFlow()
 private val _message=MutableStateFlow<FeedbackFailure?>(null);val message=_message.asStateFlow()
 private val _recommendations=MutableStateFlow<List<JsonObject>>(emptyList());val recommendations=_recommendations.asStateFlow()
 private val _recommendationError=MutableStateFlow<FeedbackFailure?>(null);val recommendationError=_recommendationError.asStateFlow()
 private var job:Job?=null
 private fun failure(error: Throwable): FeedbackFailure {
  val issue = feedbackFailure(error, isDeviceOffline(getApplication<Application>()))
  android.util.Log.e("Dashboard", "Refresh failed", error)
  return issue
 }
 fun refresh(start:String?=null,end:String?=null) {
  job?.cancel()
  job=viewModelScope.launch {
   _loading.value=true;_message.value=null
   try {
    val owner=repo.userId();val prefs=getApplication<Application>().getSharedPreferences("dashboard_$owner",0)
    val key=if(start==null)"home" else "logs_${start}_$end"
    val state=if(start==null)_data else _logs
    if(start==null){_recommendations.value=prefs.getString("recommendations",null)?.let{runCatching{Json.parseToJsonElement(it).jsonObject["posts"]?.jsonArray?.mapNotNull{r->r as? JsonObject}.orEmpty()}.getOrDefault(emptyList())}?:emptyList();_recommendationError.value=null}
    state.value=prefs.getString(key,null)?.let{Json.parseToJsonElement(it).jsonObject} ?: buildJsonObject{}
    try {
     val result=repo.v5(if(start==null)"dashboard" else "logs",buildJsonObject {if(start!=null){put("start",start);put("end",end)}})
     if(repo.userId()!=owner)error("Please reopen this page after switching accounts.")
     state.value=result;prefs.edit().putString(key,result.toString()).apply()
    } catch(t:Throwable) { if(t is CancellationException)throw t;_message.value=failure(t) }
    if(start==null)try{
     val recommendations=repo.recommendations(preferCurrentMeal=true)
     if(repo.userId()==owner){_recommendations.value=recommendations["posts"]?.jsonArray?.mapNotNull{it as? JsonObject}.orEmpty();prefs.edit().putString("recommendations",recommendations.toString()).apply()}
    }catch(t:Throwable){if(t is CancellationException)throw t;_recommendationError.value=failure(t)}
   } catch(t:Throwable){if(t is CancellationException)throw t;_message.value=failure(t)}
   finally {if(kotlin.coroutines.coroutineContext[Job]?.isActive==true)_loading.value=false}
  }
 }
}
