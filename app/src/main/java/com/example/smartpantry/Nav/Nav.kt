package com.example.smartpantry.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.smartpantry.R
import com.example.smartpantry.Screen.CommunityScreen.isDeviceOnline
import com.example.smartpantry.ui.theme.FeedbackBanner
import com.example.smartpantry.ui.theme.recipeEditorEntryMessage
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.ui.theme.rememberDeviceConnectivity
import com.example.smartpantry.Screen.Admin.AdminScreen
import com.example.smartpantry.Screen.Admin.AdminUserDetailScreen
import com.example.smartpantry.Screen.Admin.AdminModerationScreen
import com.example.smartpantry.Screen.Auth.CreateAccountScreen
import com.example.smartpantry.Screen.Auth.LoginScreen
import com.example.smartpantry.Screen.Auth.ResetPasswordScreen
import com.example.smartpantry.Screen.CommunityScreen.CommunityScreen
import com.example.smartpantry.Screen.FoodLog.FoodLogAnalysisScreen
import com.example.smartpantry.Screen.FoodLog.FoodLogRecordScreen
import com.example.smartpantry.Screen.FoodLog.FoodLogViewModel
import com.example.smartpantry.Screen.FoodLog.WasteLogScreen
import com.example.smartpantry.Screen.Home.UserDashboardScreen
import com.example.smartpantry.Screen.IngredientUI.CreateIngredientScreen
import com.example.smartpantry.Screen.IngredientUI.EditIngredientScreen
import com.example.smartpantry.Screen.IngredientUI.IngredientDetailScreen
import com.example.smartpantry.Screen.IngredientUI.InventoryScreen
import com.example.smartpantry.Screen.InventoryUI.AddInventoryFlowScreen
import com.example.smartpantry.Screen.Notifications.NotificationScreen
import com.example.smartpantry.Screen.Profile.AccountSecurityScreen
import com.example.smartpantry.Screen.Profile.ProfileRepository
import com.example.smartpantry.Screen.Profile.ProfileScreen
import com.example.smartpantry.Screen.RecipeUI.CreateRecipeScreen
import com.example.smartpantry.Screen.RecipeUI.RecipeDetailScreen
import com.example.smartpantry.Screen.RecipeUI.RecipeScreen
import com.example.smartpantry.Screen.Shopping.ShoppingListScreen
import com.example.smartpantry.Screen.SplashScreen
import com.example.smartpantry.model.rows
import com.example.smartpantry.model.str
import com.example.smartpantry.storage.NotificationBadge
import com.example.smartpantry.storage.NotificationRepository
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.viewmodel.AdminViewModel
import com.example.smartpantry.viewmodel.AuthViewModel
import com.example.smartpantry.viewmodel.IngredientUserViewModel
import com.example.smartpantry.viewmodel.IngredientViewModel
import com.example.smartpantry.viewmodel.ProfileViewModel
import com.example.smartpantry.viewmodel.recipe_vm
import com.google.ai.edge.litert.support.label.Category
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.delay

private const val INGREDIENT_PICKER_RETURN = "reopen_add_ingredient"

@Composable
private fun ingredientPickerReturn(entry: NavBackStackEntry): Boolean {
    val returned by entry.savedStateHandle.getStateFlow(INGREDIENT_PICKER_RETURN, false).collectAsState()
    return returned
}

data class BottomNavItem(
    val route: String,
    val label: String,
    val iconPath: String
)

@Composable
fun AppNavHost(
    startRoute: String,
    navController: NavHostController = rememberNavController(),
    externalLink: String = "",
    onLinkHandled: () -> Unit = {}
) {
    val items = listOf(
        BottomNavItem(
            "home", stringResource(R.string.nav_home),
            "M3 10 L12 3 L21 10 M5 9 V21 H10 V15 H14 V21 H19 V9"
        ),
        BottomNavItem(
            "pantry", stringResource(R.string.nav_pantry),
            "M7 3 H17 V6 H7 Z M8 6 L5 10 V19 Q5 21 7 21 H17 Q19 21 19 19 V10 L16 6 M5 12 H19"
        ),
        BottomNavItem(
            "recipes", stringResource(R.string.nav_recipes),
            "M7 14 C2 14 2 7 7 7 C8 2 16 2 17 7 C22 7 22 14 17 14 V21 H7 Z M7 17 H17"
        ),
        BottomNavItem(
            "records", stringResource(R.string.nav_log),
            "M5 20 V14 M10 20 V10 M15 20 V6 M20 20 V3"
        ),
        BottomNavItem(
            "profile", stringResource(R.string.nav_profile),
            "M16 8 A4 4 0 1 1 8 8 A4 4 0 1 1 16 8 M4 21 C4 13 20 13 20 21"
        )
    )

    val adminItems = listOf(
        BottomNavItem("admin_dashboard", "Dashboard", "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z"),
        BottomNavItem("admin_allUser", "Users", "M10 8 A3 3 0 1 1 4 8 A3 3 0 1 1 10 8 M2 20 C2 13 12 13 12 20 M20 9 A2.5 2.5 0 1 1 15 9 A2.5 2.5 0 1 1 20 9 M14 15 C19 14 22 16 22 20"),
        BottomNavItem("admin_catalog", "Reviews", "M5 9 H19 L17.5 20 H6.5 Z M9 9 L12 4 L15 9"),
        BottomNavItem("admin_profile", "Profile", "M16 8 A4 4 0 1 1 8 8 A4 4 0 1 1 16 8 M4 21 C4 13 20 13 20 21")
    )
    val adminRoutes = listOf("admin_dashboard", "admin_allUser", "admin_catalog", "admin_profile")
    var showAdminLogout by rememberSaveable { mutableStateOf(false) }

    val goHome: () -> Unit = {
        val returned = navController.popBackStack("home", false, true)
        if (!returned) navController.navigate("home") {
            launchSingleTop = true
            popUpTo(navController.graph.id)
        }
    }

    // ViewModels
    val authViewModel: AuthViewModel = viewModel()
    val adminVm: AdminViewModel = viewModel()
    val profileViewModel: ProfileViewModel = viewModel()
    val profile by profileViewModel.profile.collectAsState()

    val adminLogout: () -> Unit = {
        adminVm.reset()
        profileViewModel.logout()
        navController.navigate("login") { popUpTo(0) { inclusive = true } }
    }

    val foodLogVm: FoodLogViewModel = viewModel()

    val ingredientVm: IngredientViewModel = viewModel()
    val recipeVm: recipe_vm = viewModel()
    val ingredientUserVm: IngredientUserViewModel = viewModel()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    var communityRoot by rememberSaveable { mutableStateOf(true) }
    val bottomNavRoutes = listOf("home", "pantry", "recipes", "records?week={week}","records", "profile")

    val sessionStatus by supabase.auth.sessionStatus.collectAsState()

    LaunchedEffect(sessionStatus) {
        when (sessionStatus) {
            is SessionStatus.Authenticated -> profileViewModel.refresh()
            is SessionStatus.NotAuthenticated -> {
                val route = navController.currentBackStackEntry?.destination?.route
                if (route !in listOf("login", "register", "forgot_password")) {
                    navController.navigate("login") { popUpTo(0) { inclusive = true } }
                }
            }
            else -> {}
        }
    }

    val appContext=LocalContext.current
    val owner=supabase.auth.currentUserOrNull()?.id
    val connection = rememberDeviceConnectivity()
    var accountVerified by remember(owner, connection.validated) {
        mutableStateOf(false)
    }

    var inactiveAccountDetected by remember {
        mutableStateOf(false)
    }
    var editorEntryMessage by remember(currentRoute) { mutableStateOf<String?>(null) }
    fun navigateToRecipeEditor(route: String, editing: Boolean = false) {
        if (isDeviceOnline(appContext)) navController.navigate(route)
        else editorEntryMessage = recipeEditorEntryMessage(editing)
    }
    LaunchedEffect(editorEntryMessage, connection.validated) {
        if (connection.validated) editorEntryMessage = null
        else if (editorEntryMessage != null) {
            kotlinx.coroutines.delay(5000)
            editorEntryMessage = null
        }
    }
    var wasOffline by remember(owner) { mutableStateOf(!connection.validated) }
    LaunchedEffect(owner, connection.validated, accountVerified) {
        if (owner != null &&
            connection.validated &&
            accountVerified
        ) {
            ingredientUserVm.refreshInventory()
            foodLogVm.loadMonth()
        }
    }
    val shoppingOpen = currentRoute == "shopping_list"

    LaunchedEffect(
        owner,
        connection.validated,
        shoppingOpen,
        accountVerified
    ) {
        if (owner == null) return@LaunchedEffect

        if (!connection.validated) {
            wasOffline = true
        } else if (accountVerified && wasOffline && shoppingOpen) {
            wasOffline = false
            ingredientVm.refreshIngredients(force = true)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(owner, connection.validated, lifecycle, currentRoute) {
        accountVerified = false

        if (owner == null || !connection.validated) {
            return@LaunchedEffect
        }

        if (currentRoute == null ||
            currentRoute in listOf(
                "login",
                "register",
                "forgot_password"
            )
        ) {
            return@LaunchedEffect
        }

        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            accountVerified = false

            while (true) {
                try {
                    val currentProfile =
                        ProfileRepository.loadMyProfile()

                    if (!currentProfile.isActive) {
                        accountVerified = false
                        inactiveAccountDetected = true

                        try {
                            ProfileRepository.signOut()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            supabase.auth.clearSession()
                        }

                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }

                        break
                    }

                    accountVerified = true

                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e

                } catch (e: Exception) {
                    accountVerified = false

                    android.util.Log.w(
                        "AccountStatus",
                        "Could not verify account status",
                        e
                    )
                }

                delay(30_000)
            }
        }
    }
    val pantryBatches by ingredientUserVm.inventory.collectAsState()
    val hasPendingPantryTransfers = pantryBatches.any { (it.id ?: 0) < 0 && it.sourceShoppingItemId != null }
    LaunchedEffect(
        owner,
        connection.validated,
        hasPendingPantryTransfers,
        accountVerified
    ) {
        if (owner == null ||
            !connection.validated ||
            !hasPendingPantryTransfers ||
            !accountVerified
        ) return@LaunchedEffect

        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            ingredientVm.refreshIngredients(force = true)

            while (true) {
                try {
                    kotlinx.coroutines.withTimeoutOrNull(30_000) {
                        ingredientUserVm.syncShoppingTransfers()
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (problem: Exception) {
                    android.util.Log.w(
                        "PantrySync",
                        "Could not sync the pending pantry batch",
                        problem
                    )
                }

                kotlinx.coroutines.delay(20_000)
            }
        }
    }
    LaunchedEffect(owner,sessionStatus){
        if(sessionStatus is SessionStatus.Authenticated || sessionStatus is SessionStatus.NotAuthenticated)
            com.example.smartpantry.timers.RecipeTimers.bindOwner(appContext,owner.orEmpty())
    }
    LaunchedEffect(owner, lifecycle) {
        NotificationBadge.count.value = 0
        if (owner != null) {
            val notifications = NotificationRepository(appContext, owner)
            NotificationBadge.count.value = notifications.cached()["unread"]?.toString()?.toLongOrNull() ?: 0L
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try { notifications.call() }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { }
            }
        }
    }
    LaunchedEffect(externalLink,sessionStatus,accountVerified){
        if(externalLink.isNotBlank() && accountVerified && sessionStatus is SessionStatus.Authenticated){
            val uri=android.net.Uri.parse(externalLink)
            val linkOwner = uri.getQueryParameter("timerOwner") ?: uri.getQueryParameter("notificationOwner")
            if (linkOwner != null && linkOwner != owner) { onLinkHandled(); return@LaunchedEffect }
            uri.getQueryParameter("notificationEvent")?.let { event ->
                val notifications = NotificationRepository(appContext, owner)
                val row = notifications.cached().rows("items").firstOrNull { it.str("event_key") == event }
                if (row != null) runCatching { notifications.changeLocal(listOf(row), clear = false) }
            }
            when(uri.host){
                "private_recipe"->uri.lastPathSegment?.toLongOrNull()?.takeIf{it>0}?.let{navController.navigate("community_post/${-it}")}
                "recipe" -> uri.lastPathSegment?.toLongOrNull()?.takeIf { it > 0 }?.let { post ->
                    val comment = uri.getQueryParameter("comment")?.toLongOrNull() ?: 0L
                    if (comment > 0) navController.navigate("notification_post/$post?comment=$comment")
                    else navController.navigate("community_post/$post")
                }
                "shopping" -> navController.navigate("shopping_list")
                "notifications"->navController.navigate("notifications")
                "batch"->{val parts=uri.pathSegments;val ing=parts.getOrNull(0)?.toLongOrNull();val batch=parts.getOrNull(1)?.toLongOrNull();if(ing!=null&&batch!=null)navController.navigate("ingredient_detail/$ing?batchId=$batch")}
            }
            onLinkHandled()
        }
    }
    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = startRoute,
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            enterTransition = { slideInHorizontally(tween(220)){it} + fadeIn(tween(220)) },
            exitTransition = { slideOutHorizontally(tween(220)){-it} + fadeOut(tween(220)) },
            popEnterTransition = { slideInHorizontally(tween(220)){-it} + fadeIn(tween(220)) },
            popExitTransition = { slideOutHorizontally(tween(220)){it} + fadeOut(tween(220)) }
        ) {
            composable("login") {
                LaunchedEffect(Unit) {
                    if (inactiveAccountDetected) {
                        authViewModel.showInactiveAccountError()
                        inactiveAccountDetected = false
                    } else {
                        authViewModel.clearError()
                    }
                }
                LaunchedEffect(authViewModel.needsVerification) {
                    if (authViewModel.needsVerification) {
                        authViewModel.needsVerification = false
                        navController.navigate("register")
                    }
                }
                LoginScreen(
                    vm = authViewModel,
                    onLoggedIn = {
                        profileViewModel.refresh()
                        navController.navigate("home") { popUpTo("login") { inclusive = true } }
                    },
                    onCreateAccount = { authViewModel.resetRegistration(); navController.navigate("register") },
                    onForgotPassword = { navController.navigate("forgot_password") }
                )
            }
            composable("forgot_password") { entry ->
                LaunchedEffect(entry.id) { authViewModel.startReset(entryId = entry.id) }
                ResetPasswordScreen(
                    vm = authViewModel,
                    loggedIn = false,
                    onBack = { navController.popBackStack() },
                    onFinished = { navController.navigate("login") { popUpTo(0) { inclusive = true } } }
                )
            }

            composable("change_password") { entry ->
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("Change Password") { navController.popBackStack() }
                    return@composable
                }
                val email = profile?.email
                LaunchedEffect(email, entry.id) { if (email != null) authViewModel.startReset(knownEmail = email, entryId = entry.id) }
                ResetPasswordScreen(
                    vm = authViewModel,
                    loggedIn = true,
                    onBack = { navController.popBackStack() },
                    onFinished = { navController.popBackStack() }
                )
            }
            composable("register") {
                LaunchedEffect(Unit) { authViewModel.clearError() }
                CreateAccountScreen(
                    vm = authViewModel,
                    onVerified = {
                        profileViewModel.refresh()
                        navController.navigate("home") { popUpTo(0) { inclusive = true } }
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("home") {
                if (profile?.role == "admin") {
                    LaunchedEffect(Unit) {
                        navController.navigate("admin_dashboard") { popUpTo("home") { inclusive = true } }
                    }
                } else {
                    UserDashboardScreen(
                        foodLogVm = foodLogVm,
                        onOpenCommunityPost = { id -> navController.navigate("community_post/$id") },
                        onShoppingList = { navController.navigate("shopping_list") },
                        onPantry = { navController.navigate("pantry") },
                        onRecipes = { navController.navigate("recipes") },
                        onRecords = { navController.navigate("records?week=true") },
                        onIngredient = { id -> navController.navigate("ingredient_detail/$id") },
                        onPantryBatch = { id,batch -> navController.navigate("ingredient_detail/$id") },
                        onCreateIngredient = {navController.navigate("add")},
                        onAddPantry = {navController.navigate("add_ingredient")},
                        onCreateRecipe = {navigateToRecipeEditor("community_create")},
                        onProfile = {navController.navigate("profile")},
                        userName = profile?.displayName.orEmpty(),
                        avatarUrl = profile?.avatarUrl
                    )
                }
            }

            composable("pantry") {
                InventoryScreen(
                    onAddInventoryClick = { navController.navigate("add_ingredient") },
                    onCreateIngredientClick = { navController.navigate("add") },
                    onEditIngredientClick = { id -> navController.navigate("edit_ingredient/$id") },
                    onIngredientClick = { id -> navController.navigate("ingredient_detail/$id") },
                    onEditClick = { id -> navController.navigate("edit_inventory/$id") },
                    vm = ingredientUserVm,
                    ingredientVm = ingredientVm,
                    onBack = goHome
                )
            }

            composable(
                route = "ingredient_detail/{ingredientId}?batchId={batchId}",
                arguments = listOf(navArgument("ingredientId") { type = NavType.LongType },navArgument("batchId"){type=NavType.LongType;defaultValue=0L})
            ) { entry ->
                val id = entry.arguments?.getLong("ingredientId") ?: 0L
                IngredientDetailScreen(
                    ingredientId = id,
                    onBackClick = { navController.popBackStack() },
                    onEditClick = { navController.navigate("edit_ingredient/$id") },
                    onAddInventoryClick = { _ -> navController.navigate("add_ingredient") },
                    onRecipeClick = { rId ->
                        navController.navigate("community_post/${-rId}")

                    },
                    ingredientVm = ingredientVm,
                    inventoryVm = ingredientUserVm,
                    recipeVm = recipeVm
                )
            }

            composable("edit_ingredient/{ingredientId}") { entry ->
                val id = entry.arguments?.getString("ingredientId")?.toLongOrNull() ?: 0L
                EditIngredientScreen(
                    ingredientId = id,
                    onBackClick = { navController.popBackStack() }
                )
            }



            val openCreateIngredient: (String) -> Unit = { suggestedName ->
                val encoded = android.net.Uri.encode(suggestedName.trim().take(50))
                navController.navigate("add?name=$encoded") { launchSingleTop = true }
            }
            // --- RECIPES TAB ---
            composable("recipes") { entry ->
                val reopen = ingredientPickerReturn(entry)
                CommunityScreen(
                    ingredientPickerReturned = reopen,
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onBack = goHome,
                    onRootChanged = { communityRoot = it },
                    bottomNavigationOnHome = true,
                    onPersonalRecipes = { navController.navigate("personal_recipes") },
                    onShoppingList = { navController.navigate("shopping_list") },
                    onCreateCustomIngredient = openCreateIngredient,
                    recipeVm = recipeVm
                )
            }
            composable(
                "community_post/{postId}",
                arguments = listOf(navArgument("postId") { type = NavType.LongType })
            ) { entry ->
                val reopen = ingredientPickerReturn(entry)
                CommunityScreen(
                    ingredientPickerReturned = reopen,
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onCreateCustomIngredient = openCreateIngredient,
                    initialPostId = entry.arguments!!.getLong("postId"),
                    onPersonalRecipes = { navController.navigate("personal_recipes") },
                    onShoppingList = { navController.navigate("shopping_list") },
                    onBack = { navController.popBackStack() }
                )
            }


            composable("community_create") { entry ->
                val reopen = ingredientPickerReturn(entry)
                CommunityScreen(
                    ingredientPickerReturned = reopen,
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onCreateCustomIngredient = openCreateIngredient,
                    startCreate = true,
                    onPersonalRecipes = { navController.navigate("personal_recipes") },
                    onShoppingList = { navController.navigate("shopping_list") },
                    onBack = { navController.popBackStack() }
                )
            }



            composable("personal_recipes") {
                Column(Modifier.fillMaxSize()) {
                    TextButton(onClick = { navController.popBackStack() }) { Text("‹ Back to community") }
                    Box(Modifier.weight(1f)) {
                        RecipeScreen(
                            onCreateClick = { navigateToRecipeEditor("create_recipe") },
                            onRecipeClick = { id ->
                                navController.navigate("community_post/$id")                            },
                            onEditClick = { id -> navigateToRecipeEditor("editRecipe/$id", editing = true) },
                            recipeVm = recipeVm,
                            onBackClick = { navController.popBackStack() }
                        )
                    }
                }
            }

            composable(
                route = "recipe_detail/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments!!.getLong("id")
                RecipeDetailScreen(
                    recipeId = id,
                    onBackClick = { navController.popBackStack() },
                    onEditClick = { navigateToRecipeEditor("editRecipe/$id", editing = true) },
                    recipeVm = recipeVm
                )
            }



            composable(
                route = "records?week={week}",
                arguments = listOf(navArgument("week") { type = NavType.BoolType; defaultValue = false })
            ) { entry ->
                WasteLogScreen(
                    vm = foodLogVm,
                    onBack = { navController.popBackStack() },
                    onAnalysis = { navController.navigate("foodAnalysis") },
                    onAdd = { foodLogVm.editing = null; navController.navigate("foodLogForm") },
                    onEdit = { foodLogVm.editing = it; navController.navigate("foodLogForm") }
                )
            }

            composable("records") {
                WasteLogScreen(
                    vm = foodLogVm,
                    onBack = { navController.popBackStack() },
                    onAnalysis = { navController.navigate("foodAnalysis") },
                    onAdd = { foodLogVm.editing = null; navController.navigate("foodLogForm") },
                    onEdit = { foodLogVm.editing = it; navController.navigate("foodLogForm") }
                )
            }
            composable("foodLogForm") {
                FoodLogRecordScreen(vm = foodLogVm, onBack = { navController.popBackStack() })
            }
            composable("foodAnalysis") {
                FoodLogAnalysisScreen(
                    vm = foodLogVm,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("admin_allUser") {
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("User Management")
                    return@composable
                }
                if (profile?.role == "admin") {
                    AdminScreen(
                        vm = adminVm,
                        onUserClick = { userId ->
                            navController.navigate("admin_user_detail/$userId")
                        }
                    )
                } else {
                    LaunchedEffect(Unit) {
                        navController.navigate("home") { popUpTo(0) }
                    }
                }
            }
            composable("admin_dashboard") {
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("Dashboard")
                    return@composable
                }
                Box(Modifier.fillMaxSize().padding(bottom = 96.dp)) {
                    if (profile?.role == "admin") com.example.smartpantry.Screen.Admin.AdminDashboard(
                        onUsers = { filter ->
                            adminVm.query = ""
                            adminVm.filter = filter
                            adminVm.search()
                            navController.navigate("admin_allUser") { launchSingleTop = true; popUpTo("admin_dashboard") }
                        },
                        onReviews = { navController.navigate("admin_catalog") { launchSingleTop = true; popUpTo("admin_dashboard") } }
                    )
                }
            }
            composable("admin_catalog") {
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("Recipe Reviews")
                    return@composable
                }
                if (profile?.role == "admin") AdminModerationScreen("reviews", "", { navController.popBackStack() }) { navController.navigate("admin_review/$it") }
            }
            composable("admin_recipes/{target}") { entry ->
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("Published Recipes") {
                        navController.popBackStack()
                    }
//                    return@composable
                }
                if (profile?.role == "admin") AdminModerationScreen("recipes", entry.arguments?.getString("target").orEmpty(), { navController.popBackStack() }) { navController.navigate("admin_edit/$it") }
            }
            composable("admin_edit/{target}") { entry ->
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("Edit Recipe") { navController.popBackStack() }
                    return@composable
                }
                if (profile?.role == "admin") AdminModerationScreen("edit", entry.arguments?.getString("target").orEmpty(), { navController.popBackStack() })
            }
            composable("admin_review/{target}") { entry ->
                if (profile?.role == "admin" && connection.offline) {
                    AdminOfflinePage("Review Detail") { navController.popBackStack() }
                    return@composable
                }
                if (profile?.role == "admin") AdminModerationScreen("review", entry.arguments?.getString("target").orEmpty(), { navController.popBackStack() })
            }

            composable(
                route = "admin_user_detail/{userId}",
                arguments = listOf(
                    navArgument("userId") {
                        type = NavType.StringType
                    }
                )
            ) { entry ->
                val userId = entry.arguments
                    ?.getString("userId").orEmpty()

                when {
                    profile?.role == "admin" && connection.offline -> {
                        AdminOfflinePage("User Detail") { navController.popBackStack() }
                    }
                    profile == null -> {
                        LoadingBox()
                    }

                    profile?.role != "admin" -> {
                        LaunchedEffect(Unit) {
                            navController.navigate("home") {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }

                    userId.isBlank() -> {
                        LaunchedEffect(Unit) {
                            navController.popBackStack()
                        }
                    }

                    else -> {
                        AdminUserDetailScreen(
                            userId = userId,
                            vm = adminVm,
                            onRecipes = { navController.navigate("admin_recipes/$userId") },
                            onBack = {
                                adminVm.close()
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }
            composable("admin_profile") {
                val p = profile
                LaunchedEffect(owner, connection.validated) { if (owner != null && !connection.offline) profileViewModel.refresh() }
                if (p == null) {
                    LoadingBox()
                } else {
                    ProfileScreen(
                        profile = p,
                        onChangePassword = { navController.navigate("change_password") },
                        onAccountSecurity = {},
                        onMyFavourite = {},
                        onShoppingList = {},
                        onLogout = { showAdminLogout = true },
                        allowAccountChanges = !connection.offline,
                        loadIssue = if (connection.offline) FeedbackFailure.OFFLINE else profileViewModel.loadIssue.collectAsState().value,
                        refreshing = profileViewModel.refreshing.collectAsState().value,
                        onRetry = profileViewModel::refresh
                    )
                }
            }

            composable("notifications") {
                NotificationScreen(onBack={navController.popBackStack()},
                    onPost={post,comment->
                        if (comment > 0) navController.navigate("notification_post/$post?comment=$comment")
                        else if (post != 0L) navController.navigate("community_post/$post")
                    },
                    onBatch={ingredient,batch->navController.navigate("ingredient_detail/$ingredient?batchId=$batch")},
                    onRecipes={query->navController.navigate("recipe_search?query=${android.net.Uri.encode(query)}")},
                    onShopping={navController.navigate("shopping_list")})
            }
            composable("notification_post/{postId}?comment={comment}",arguments=listOf(navArgument("postId"){type=NavType.LongType},navArgument("comment"){type=NavType.LongType;defaultValue=0L})){entry->
                CommunityScreen(
                    initialPostId = entry.arguments!!.getLong("postId"),
                    initialComments = true, initialCommentId = entry.arguments!!.getLong("comment"),
                    onCreateCustomIngredient = openCreateIngredient,
                    ingredientPickerReturned = ingredientPickerReturn(entry),
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onShoppingList = { navController.navigate("shopping_list") },
                    onBack = { navController.popBackStack() }
                )
            }
            composable("recipe_search?query={query}",arguments=listOf(navArgument("query"){type=NavType.StringType;defaultValue=""})){entry->
                CommunityScreen(
                    initialSearch = entry.arguments?.getString("query").orEmpty(),
                    onCreateCustomIngredient = openCreateIngredient,
                    ingredientPickerReturned = ingredientPickerReturn(entry),
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onShoppingList = { navController.navigate("shopping_list") },
                    onBack = { navController.popBackStack() }
                )
            }
            composable("my_recipes") {
                CommunityScreen(initialMine=true,onShoppingList={navController.navigate("shopping_list")},onBack={navController.popBackStack()})
            }
            composable("profile") {
                val liveProfile = profile?.takeIf { it.id == owner }
                val cachedProfile = remember(owner, liveProfile) {
                    if (liveProfile == null) owner?.let(profileViewModel::cachedProfile) else null
                }
                val visibleProfile = liveProfile ?: cachedProfile
                val loadIssue by profileViewModel.loadIssue.collectAsState()
                val issue = if (connection.offline) FeedbackFailure.OFFLINE else loadIssue
                LaunchedEffect(owner, connection.validated) {
                    if (owner != null && !connection.offline) profileViewModel.refresh()
                }
                run {
                    ProfileScreen(
                        profile = visibleProfile,
                        onChangePassword = { navController.navigate("change_password") },
                        onAccountSecurity = { navController.navigate("account_security") },
                        onMyFavourite = { navController.navigate("favourites") },
                        onShoppingList = { navController.navigate("shopping_list") },
                        onLogout = { profileViewModel.logout() },
                        onNotifications = { navController.navigate("notifications") },
                        onMyRecipes = { navController.navigate("my_recipes") },
                        allowAccountChanges = liveProfile != null && !connection.offline,
                        refreshing = profileViewModel.refreshing.collectAsState().value,
                        loadIssue = issue,
                        onRetry = profileViewModel::refresh,
                    )
                }
            }

            composable("account_security") {
                val p = profile?.takeIf { it.id == owner }
                val isAvatarBusy by profileViewModel.isAvatarBusy.collectAsState()

                if (p == null) {
                    LoadingBox()
                } else {
                    AccountSecurityScreen(
                        profile = p,
                        onSave = { profileViewModel.save(it) },
                        onChangePassword = {
                            navController.navigate("change_password")
                        },
                        onDeactivateAccount = { password ->
                            profileViewModel.deactivateAccount(password) {
                                // Existing session listener redirects to Login
                            }
                        },
                        isDeactivating = profileViewModel.isDeactivating
                            .collectAsState().value,
                        deactivationError = profileViewModel.deactivationError
                            .collectAsState().value,
                        onClearDeactivationError =
                            profileViewModel::clearDeactivationError,
                        onAvatarPicked = { uri ->
                            profileViewModel.uploadAvatar(
                                appContext.contentResolver,
                                uri
                            )
                        },
                        onRemoveAvatar = profileViewModel::removeAvatar,
                        isAvatarBusy = isAvatarBusy,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            composable("favourites") { entry ->
                val reopen = ingredientPickerReturn(entry)
                CommunityScreen(
                    ingredientPickerReturned = reopen,
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onCreateCustomIngredient = openCreateIngredient,
                    initialSaved = true,
                    onPersonalRecipes = { navController.navigate("personal_recipes") },
                    onShoppingList = { navController.navigate("shopping_list") },
                    onBack = { navController.popBackStack() }
                )
            }
            composable("shopping_list") { entry ->
                val reopen = ingredientPickerReturn(entry)
                ShoppingListScreen(
                    ingredientPickerReturned = reopen,
                    onIngredientPickerReopened = { entry.savedStateHandle[INGREDIENT_PICKER_RETURN] = false },
                    onCreateIngredient = openCreateIngredient,
                    onBack = { navController.popBackStack() },
                    onInventoryChanged = { ingredientUserVm.refreshAfterShoppingTransfer() }
                )
            }



            //--for create custom ingredient
            composable(
                route = "add?name={name}",
                arguments = listOf(
                    navArgument("name") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                var popped by remember { mutableStateOf(false) }
                val initialName = entry.arguments?.getString("name").orEmpty()

                val popBackToCommunity: () -> Unit = {
                    if (!popped) {
                        popped = true
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set(INGREDIENT_PICKER_RETURN, true)
                        if (navController.currentBackStackEntry?.destination?.route?.startsWith("add") == true) {
                            navController.popBackStack()
                        }
                    }
                }

                CreateIngredientScreen(
                    initialName = initialName,
                    onBackClick = popBackToCommunity,
                    vm = ingredientVm
                )
            }

            // --- ADD INGREDIENT TO INVENTORY ---
            composable("add_ingredient") {
                var popped by remember { mutableStateOf(false) }

                AddInventoryFlowScreen(
                    {
                        if (!popped) {
                            popped = true
                            if (navController.currentBackStackEntry?.destination?.route == "add_ingredient") {
                                navController.popBackStack(route = "add_ingredient", inclusive = true)
                            }
                        }
                    },{navController.navigate("add")},
                    onEditIngredientClick = { id -> navController.navigate("edit_ingredient/$id") },

                    vm =ingredientUserVm
                    ,
                    ingredientVm =  ingredientVm,
                    onTogglePublish = { ingredient, makePublic ->
                        val id = ingredient.ingredientId ?: return@AddInventoryFlowScreen
                        ingredientVm.togglePublish(
                            id = id,
                            ing = ingredient,
                            targetPublish = makePublic
                        )
                    }
                )
            }

            // --- ADD RECIPE ---
            composable("create_recipe") {
                var popped by remember { mutableStateOf(false) }
                CreateRecipeScreen(
                    onBackClick = {
                        if (!popped) {
                            popped = true
                            if (navController.currentBackStackEntry?.destination?.route == "create_recipe") {
                                navController.popBackStack(route = "create_recipe", inclusive = true)
                            }
                        }
                    },
                    recipeVm,
                    ingredientVm
                )
            }
        }
        if (profile?.role == "admin" && currentRoute in adminRoutes) {
            Box(Modifier.align(Alignment.BottomCenter)) {
                AdminBottomBar(adminItems, currentRoute) { route ->
                    if (route == "admin_dashboard") {
                        if (currentRoute != "admin_dashboard") {
                            val returned = navController.popBackStack(
                                "admin_dashboard",
                                inclusive = false
                            )

                            if (!returned) {
                                navController.navigate("admin_dashboard") {
                                    launchSingleTop = true
                                }
                            }
                        }
                    } else if (route != currentRoute) {
                        navController.navigate(route) {
                            launchSingleTop = true
                            popUpTo("admin_dashboard") {
                                saveState = true
                            }
                            restoreState = true
                        }
                    }
                }
            }
        } else if (currentRoute in bottomNavRoutes && (currentRoute != "recipes" || communityRoot)) {
            Box(Modifier.align(Alignment.BottomCenter)) {
                FloatingBottomBar(items, currentRoute, { route ->
                    if (route == "home") goHome()
                    else if (route != navController.currentBackStackEntry?.destination?.route) navController.navigate(route) { launchSingleTop = true; popUpTo("home") { saveState = true }; restoreState = true }
                }, {})
            }
        }

        editorEntryMessage?.let { message ->
            Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 16.dp, vertical = 64.dp)) {
                FeedbackBanner(title = "You’re offline", detail = message, failure = FeedbackFailure.OFFLINE)
            }
        }

        if (showAdminLogout) {
            AlertDialog(
                onDismissRequest = { showAdminLogout = false },
                title = { Text("Log out?") },
                text = { Text("You will need to sign in again.") },
                confirmButton = { TextButton(onClick = { showAdminLogout = false; adminLogout() }) { Text("Log out") } },
                dismissButton = { TextButton(onClick = { showAdminLogout = false }) { Text("Cancel") } }
            )
        }
    }
}

@Composable
fun AppRoot(externalLink:String="",onLinkHandled:()->Unit={}) {
    val navController = rememberNavController()
    val status by supabase.auth.sessionStatus.collectAsState()
    var initialRoute by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(status) {
        if (initialRoute == null && status !is SessionStatus.Initializing) {
            initialRoute = if (status is SessionStatus.Authenticated) "home" else "login"
        }
    }
    var splashFinished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(900); splashFinished = true }
    val start = initialRoute
    Box(Modifier.fillMaxSize()) {
        if (start != null) AppNavHost(startRoute = start, navController = navController,externalLink=externalLink,onLinkHandled=onLinkHandled)
        AnimatedVisibility(
            visible = !splashFinished || start == null,
            enter = fadeIn(tween(180)), exit = fadeOut(tween(220))
        ) { SplashScreen() }
    }
}

@Composable
private fun LoadingBox() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun FloatingBottomBar(
    items: List<BottomNavItem>,
    currentRoute: String?,
    onTabSelected: (String) -> Unit,
    onAddClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(26.dp),
        color = scheme.background,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                NavBarTab(item=item,selected=currentRoute?.substringBefore('?')==item.route,onClick={onTabSelected(item.route)},modifier=Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AdminBottomBar(
    items: List<BottomNavItem>,
    currentRoute: String?,
    onTabSelected: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.background,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                NavBarTab(
                    item = item,
                    selected = currentRoute == item.route,
                    onClick = { onTabSelected(item.route) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun NavBarTab(
    item: BottomNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (selected) scheme.primary else scheme.onSurfaceVariant

    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 30.dp)
                .background(
                    if (selected) scheme.primaryContainer else Color.Transparent,
                    RoundedCornerShape(15.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            OutlineIcon(item.iconPath, tint)
        }

        Text(
            text = item.label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun OutlineIcon(iconPath: String, tint: Color) {
    val path = remember(iconPath) {
        PathParser().parsePathString(iconPath).toPath()
    }

    Canvas(modifier = Modifier.size(21.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = center.copy(x = 0f, y = 0f)) {
            drawPath(
                path = path,
                color = tint,
                style = Stroke(
                    width = 1.7f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
@Composable
private fun AdminOfflinePage(title: String, onBack: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) TextButton(onClick = onBack) { Text("Back") }
            Text(title, style = MaterialTheme.typography.headlineMedium)
        }
        FeedbackBanner(title = "You’re offline", detail = "Connect to the internet to use this administrator feature.", failure = FeedbackFailure.OFFLINE)
    }
}
