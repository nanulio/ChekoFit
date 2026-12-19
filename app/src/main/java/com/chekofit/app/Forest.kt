package com.chekofit.app
import androidx.compose.material.icons.automirrored.outlined.MenuBook

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Tab(val label:String, val icon:ImageVector, val heading:String, val hint:String) {
    HOME("Главная", Icons.Outlined.Home, "Мой дневник", ""),
    TRAIN("Тренировки", Icons.Outlined.FitnessCenter, "История тренировок", "Здесь появятся завершённые тренировки и их результаты."),
    MOVES("Упражнения", Icons.AutoMirrored.Outlined.MenuBook, "Каталог упражнений", ""),
    STATS("Прогресс", Icons.Outlined.BarChart, "Мои результаты", ""),
    ME("Профиль", Icons.Outlined.Person, "Мои настройки", "")
}

@Composable
fun Forest(theme: String, onTheme:(String)->Unit, model: FitModel) {
    val dark = theme == "DARK" || (theme == "SYSTEM" && androidx.compose.foundation.isSystemInDarkTheme())
    val activity = androidx.activity.compose.LocalActivity.current
    androidx.compose.runtime.SideEffect {
        activity?.window?.let { window ->
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
        }
    }
    val colors = if (dark) darkColorScheme(
        background=Color(0xff101711), surface=Color(0xff1c271f), primary=Color(0xffacd4ae),
        onBackground=Color(0xffedf3e9), onSurface=Color(0xffedf3e9), onSurfaceVariant=Color(0xffbdcabe),
        secondaryContainer=Color(0xff344f3b)
    ) else lightColorScheme(
        background=Color(0xfff4f6ef), surface=Color.White, primary=Color(0xff346340),
        onBackground=Color(0xff172b1b), onSurface=Color(0xff172b1b), onSurfaceVariant=Color(0xff475a4c),
        secondaryContainer=Color(0xffdcefdc)
    )
    val sessions by model.sessions.collectAsStateWithLifecycle()
    MaterialTheme(colorScheme=colors.copy(onPrimary = colors.background)) {
        BackupDialogs(model)
        val nav=rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val selected=entry?.destination?.route ?: Tab.HOME.name
        val go:(Tab)->Unit={ tab ->
            if(selected!=tab.name) nav.navigate(tab.name) {
                popUpTo(Tab.HOME.name) { saveState=true }
                launchSingleTop=true
                restoreState=true
            }
        }
        var checked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(sessions != null) {
            if (!checked && sessions != null) {
                checked = true
                if (sessions?.any { it.session.status == "ACTIVE" } == true) go(Tab.TRAIN)
            }
        }
        Scaffold(bottomBar={
            Column {
            if (sessions?.any { it.session.status == "ACTIVE" } == true) RestPanel()
            NavigationBar(containerColor=colors.surface, tonalElevation=0.dp) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected=selected==tab.name, onClick={go(tab)},
                        icon={Icon(tab.icon,tab.label)},
                        label={Text(when(tab){
                            Tab.TRAIN->"Зал"
                            Tab.MOVES->"Каталог"
                            else->tab.label
                        },fontSize=11.sp)},
                        colors=NavigationBarItemDefaults.colors(
                            selectedIconColor=colors.primary,selectedTextColor=colors.primary,
                            unselectedIconColor=colors.onSurfaceVariant,unselectedTextColor=colors.onSurfaceVariant)
                    )
                }
            }
            }
        }) { padding ->
            NavHost(nav, Tab.HOME.name, Modifier.padding(padding)) {
                Tab.entries.forEach { tab ->
                    composable(tab.name) {
                        if (tab == Tab.TRAIN) {
                            Gym(model, sessions)
                            return@composable
                        }
                        if (tab == Tab.STATS) {
                            ProgressScreen(model, sessions)
                            return@composable
                        }
                        if (tab == Tab.MOVES) {
                            Catalog(model)
                            return@composable
                        }
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement=Arrangement.spacedBy(14.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Icon(Icons.Outlined.FitnessCenter,null,tint=colors.primary,modifier=Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(androidx.compose.ui.res.stringResource(R.string.app_name),fontWeight=FontWeight.Bold,color=colors.primary)
                                Spacer(Modifier.weight(1f))
                                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMMM",Locale.forLanguageTag("ru"))),
                                    style=MaterialTheme.typography.labelLarge,color=colors.onSurfaceVariant)
                            }
                            Text(tab.heading,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                            when(tab) {
                                Tab.HOME -> {
                                    val active = sessions?.find { it.session.status == "ACTIVE" }
                                    val last = sessions?.firstOrNull { it.session.status == "COMPLETED" }
                                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xff233e30))) {
                                        ForestScene()
                                        Column(Modifier.padding(20.dp)) {
                                            Text(if (active != null) "Тренировка идёт" else "В своём ритме",color=Color(0xfff2f6e9),fontWeight=FontWeight.Bold,fontSize=23.sp)
                                            Spacer(Modifier.height(6.dp))
                                            Text(active?.overview() ?: last?.let { "Последняя • " + it.stamp() + "\n" + it.overview() }
                                                ?: "Выбери упражнение и запиши первый подход.", color=Color(0xffc8ddcb))
                                            Spacer(Modifier.height(10.dp))
                                            Button(onClick = {
                                                if (active != null) go(Tab.TRAIN)
                                                else model.record({ go(Tab.TRAIN) }, key = "start") { start() }
                                            }, enabled = sessions != null, modifier = Modifier.fillMaxWidth(),
                                                colors = ButtonDefaults.buttonColors(containerColor=Color(0xffb8e2ba), contentColor=Color(0xff14341d))) {
                                                Text(if (active != null) "Продолжить тренировку" else "Начать тренировку")
                                            }
                                        }
                                    }
                                    listOf(Tab.TRAIN,Tab.MOVES,Tab.STATS).forEach { dest ->
                                        Surface(shape=RoundedCornerShape(18.dp)) {
                                            Row(Modifier.fillMaxWidth().clickable{go(dest)}.padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                                                Icon(dest.icon,null,tint=colors.primary)
                                                Text(dest.heading,Modifier.weight(1f).padding(horizontal=14.dp),fontWeight=FontWeight.SemiBold)
                                                Icon(Icons.Outlined.ChevronRight,null,tint=colors.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                                Tab.ME -> {
                                    Text("Тема оформления",fontWeight=FontWeight.SemiBold)
                                    Surface(shape=RoundedCornerShape(20.dp)) {
                                        Column(Modifier.selectableGroup()) {
                                            listOf("DARK" to "Тёмная","LIGHT" to "Светлая","SYSTEM" to "Системная").forEach { (key,label) ->
                                                Row(Modifier.fillMaxWidth().selectable(selected=theme==key,onClick={onTheme(key)},role=Role.RadioButton)
                                                    .padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                                                    Text(label,Modifier.weight(1f))
                                                    RadioButton(theme==key,null)
                                                }
                                            }
                                        }
                                    }
                                    Text("Данные хранятся на этом устройстве.",color=colors.onSurfaceVariant)
                                    BackupControls(model)
                                }
                                else -> Surface(shape=RoundedCornerShape(24.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                                        Icon(tab.icon,null,Modifier.size(48.dp),tint=colors.primary)
                                        Text(tab.hint,color=colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForestScene(){
    Canvas(Modifier.fillMaxWidth().aspectRatio(2.35f).clipToBounds()){
        val pine=Color(0xff233e30)
        val sage=Color(0xff96b699)
        val cream=Color(0xfff4efdb)
        val ink=Color(0xff122d23)
        scale(size.width/360f,size.height/154f,pivot=Offset.Zero) {
            drawRect(Brush.verticalGradient(listOf(Color(0xff496c59),sage),endY=154f),size=Size(360f,154f))
            drawCircle(cream,21f,Offset(280f,43f))
            for(i in 0..11){
                val x=i*34f
                val y=30f+(i*37%58)
                drawPath(Path().apply { moveTo(x,y);lineTo(x-41,154f);lineTo(x+41,154f);close() },Color(0xff365843))
            }
            drawOval(pine,Offset(-30f,118f),Size(420f,90f))
            fun ellipse(x:Float,y:Float,w:Float,h:Float,c:Color)=drawOval(c,Offset(x,y),Size(w,h))
            ellipse(117f,103f,126f,106f,sage)
            for(x in listOf(138f,222f)) {
                drawCircle(cream,13f,Offset(x,38f))
                drawCircle(sage,7f,Offset(x,38f))
            }
            ellipse(127f,22f,106f,105f,cream)
            drawRoundRect(Color(0xffe8a05f),Offset(128f,44f),Size(104f,13f),CornerRadius(6f))
            for(x in listOf(155f,205f))drawCircle(ink,5f,Offset(x,69f))
            ellipse(108f,80f,144f,65f,sage)
            ellipse(108f,76f,144f,60f,cream)
            for(x in listOf(133f,213f))ellipse(x,89f,14f,9f,ink)
            drawArc(ink,12f,156f,false,Offset(151f,96f),Size(58f,27f),style=Stroke(4f,cap=StrokeCap.Round))
            for(x in listOf(158f,194f))drawRoundRect(Color.White,Offset(x,121f),Size(8f,9f),CornerRadius(4f))
        }
    }
}
