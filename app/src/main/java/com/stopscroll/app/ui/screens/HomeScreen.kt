package com.stopscroll.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stopscroll.app.R
import com.stopscroll.app.isAppLimitAccessibilityServiceEnabled
import com.stopscroll.app.canPostUsageNotifications
import com.stopscroll.app.data.AccountRole
import com.stopscroll.app.data.AppLimitInfo
import com.stopscroll.app.data.evaluateCompletedDays
import com.stopscroll.app.data.getChildDailyScores
import com.stopscroll.app.data.getChildScore
import com.stopscroll.app.data.local.AppLimitCacheEntity
import com.stopscroll.app.data.local.StopScrollDatabase
import com.stopscroll.app.data.fetchTodayUsageMillis
import com.stopscroll.app.data.fetchInstalledApps
import com.stopscroll.app.data.hasUsageStatsAccess
import com.stopscroll.app.data.remote.ApiCallback
import com.stopscroll.app.data.remote.AppLimitDto
import com.stopscroll.app.data.remote.AppLimitRequest
import com.stopscroll.app.data.remote.AppUsageSyncRequest
import com.stopscroll.app.data.remote.ChildDto
import com.stopscroll.app.data.remote.ChildAppUsageDto
import com.stopscroll.app.data.remote.ChildScoreDto
import com.stopscroll.app.data.remote.CreateChildRequest
import com.stopscroll.app.data.remote.DailyScoreRequest
import com.stopscroll.app.data.remote.SessionStore
import com.stopscroll.app.data.remote.StopScrollRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    accountRole: AccountRole = AccountRole.NORMAL_USER,
    account: SessionStore.StoredAccount?,
    onNavigateToSettings: () -> Unit,
    onLogout: () -> Unit,
    onCreateAccount: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val repository = remember(context) { StopScrollRepository(context) }

    var appsList by remember { mutableStateOf<List<AppLimitInfo>>(emptyList()) }
    var selectedAppForLimit by remember { mutableStateOf<AppLimitInfo?>(null) }
    var usageAccessEnabled by remember { mutableStateOf(false) }
    var appLimitAccessibilityEnabled by remember {
        mutableStateOf(isAppLimitAccessibilityServiceEnabled(context))
    }
    var usageNotificationsEnabled by remember {
        mutableStateOf(canPostUsageNotifications(context))
    }
    var children by remember { mutableStateOf<List<ChildDto>>(emptyList()) }
    var childUsage by remember { mutableStateOf<List<ChildAppUsageDto>>(emptyList()) }
    var childUsageLoading by remember { mutableStateOf(false) }
    var childUsageError by remember { mutableStateOf<String?>(null) }
    var usageSyncError by remember { mutableStateOf<String?>(null) }
    var childScoresById by remember { mutableStateOf<Map<Long, List<ChildScoreDto>>>(emptyMap()) }
    var scoreLoadingIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var scoreErrorsById by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var parentScoreRefreshTrigger by remember { mutableIntStateOf(0) }
    var selectedChild by remember { mutableStateOf<ChildDto?>(null) }
    var remoteLimits by remember { mutableStateOf<Map<String, AppLimitDto>>(emptyMap()) }
    var childLimitsLoaded by remember { mutableStateOf(false) }
    var childScore by remember(account?.id) {
        mutableIntStateOf(account?.id?.let { getChildScore(context, it) } ?: 0)
    }
    var scoreEvaluationTrigger by remember { mutableIntStateOf(0) }
    var familyError by remember { mutableStateOf<String?>(null) }
    var scoreSyncError by remember { mutableStateOf<String?>(null) }
    var familyLoading by remember { mutableStateOf(false) }
    var showAddChildDialog by remember { mutableStateOf(false) }
    var childName by remember { mutableStateOf("") }
    var childEmail by remember { mutableStateOf("") }
    var childPassword by remember { mutableStateOf("") }
    var childFormError by remember { mutableStateOf<String?>(null) }
    var isCreatingChild by remember { mutableStateOf(false) }
    var parentBottomTab by remember { mutableStateOf("moi") }
    val lazyListState = rememberLazyListState()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        usageNotificationsEnabled = canPostUsageNotifications(context)
    }

    val currentApps by rememberUpdatedState(appsList)
    val currentRemoteLimits by rememberUpdatedState(remoteLimits)
    val refreshApps = remember(context, coroutineScope, accountRole, account?.id) {
        {
            coroutineScope.launch {
                val previousApps = currentApps.associateBy { it.packageName }
                val (installedApps, accessEnabled, usageAndPersonalLimits) = withContext(Dispatchers.IO) {
                    val hasAccess = hasUsageStatsAccess(context)
                    val usage = if (hasAccess) {
                        fetchTodayUsageMillis(context)
                    } else {
                        emptyMap()
                    }
                    val personalLimits = if (accountRole != AccountRole.CHILD && account != null) {
                        val dao = StopScrollDatabase.getInstance(context).appLimitCacheDao()
                        dao.migrateLegacyLimits(account.id)
                        dao.getForAccount(account.id).associateBy { it.packageName }
                    } else {
                        emptyMap()
                    }
                    Triple(fetchInstalledApps(context), hasAccess, usage to personalLimits)
                }
                val usageByPackage = usageAndPersonalLimits.first
                val personalLimits = usageAndPersonalLimits.second
                val installedPackageNames = installedApps.mapTo(mutableSetOf()) { it.packageName }
                val appsWithUsage = installedApps + usageByPackage.keys
                    .filter { it != context.packageName && it !in installedPackageNames }
                    .map { packageName ->
                        AppLimitInfo(
                            packageName = packageName,
                            appName = packageName,
                            icon = null
                        )
                    }
                usageAccessEnabled = accessEnabled
                appsList = appsWithUsage.map { installedApp ->
                    val previous = previousApps[installedApp.packageName]
                    val syncedLimit = currentRemoteLimits[installedApp.packageName]
                    val personalLimit = personalLimits[installedApp.packageName]
                    installedApp.copy(
                        limitMinutes = if (accountRole != AccountRole.CHILD) {
                            personalLimit?.limitMinutes ?: previous?.limitMinutes ?: installedApp.limitMinutes
                        } else {
                            syncedLimit?.limitMinutes ?: previous?.limitMinutes ?: installedApp.limitMinutes
                        },
                        isLimited = if (accountRole != AccountRole.CHILD) {
                            personalLimit?.limited ?: previous?.isLimited ?: false
                        } else {
                            syncedLimit?.isLimited
                                ?: if (accountRole == AccountRole.CHILD) false else previous?.isLimited ?: false
                        },
                        usageMillis = usageByPackage[installedApp.packageName] ?: 0L
                    )
                }
                if (accountRole == AccountRole.CHILD && account != null && accessEnabled) {
                    repository.syncMyUsage(
                        AppUsageSyncRequest(
                            currentUsageDate(),
                            appsWithUsage.map { installedApp ->
                                AppUsageSyncRequest.Entry(
                                    installedApp.packageName,
                                    installedApp.appName,
                                    usageByPackage[installedApp.packageName] ?: 0L
                                )
                            }
                        ),
                        object : ApiCallback<Void> {
                            override fun onSuccess(value: Void?) {
                                usageSyncError = null
                            }

                            override fun onError(message: String) {
                                usageSyncError = message
                            }
                        }
                    )
                }
            }
        }
    }

    LaunchedEffect(children, accountRole, parentScoreRefreshTrigger) {
        if (accountRole == AccountRole.PARENT) {
            val childIds = children.map { it.id }.toSet()
            childScoresById = childScoresById.filterKeys { it in childIds }
            scoreErrorsById = emptyMap()
            scoreLoadingIds = childIds
            children.forEach { child ->
                repository.getChildScores(
                    child.id,
                    7,
                    object : ApiCallback<List<ChildScoreDto>> {
                        override fun onSuccess(value: List<ChildScoreDto>) {
                            childScoresById = childScoresById + (child.id to value)
                            scoreLoadingIds = scoreLoadingIds - child.id
                        }

                        override fun onError(message: String) {
                            scoreErrorsById = scoreErrorsById + (child.id to message)
                            scoreLoadingIds = scoreLoadingIds - child.id
                        }
                    }
                )
            }
        } else {
            childScoresById = emptyMap()
            scoreLoadingIds = emptySet()
            scoreErrorsById = emptyMap()
        }
    }

    LaunchedEffect(refreshApps, accountRole, account?.id, usageAccessEnabled) {
        refreshApps()
        if (accountRole == AccountRole.CHILD && account != null && usageAccessEnabled) {
            while (true) {
                delay(60_000L)
                refreshApps()
            }
        }
    }

    LaunchedEffect(account?.id, accountRole) {
        familyError = null
        if (accountRole == AccountRole.PARENT) {
            familyLoading = true
            repository.getChildren(object : ApiCallback<List<ChildDto>> {
                override fun onSuccess(value: List<ChildDto>) {
                    children = value
                    if (value.none { it.id == selectedChild?.id }) {
                        selectedChild = value.firstOrNull()
                    }
                    familyLoading = false
                }

                override fun onError(message: String) {
                    familyLoading = false
                    familyError = message
                }
            })
        } else if (accountRole == AccountRole.CHILD && account != null) {
            childLimitsLoaded = false
            familyLoading = true
            repository.getMyLimits(object : ApiCallback<List<AppLimitDto>> {
                override fun onSuccess(value: List<AppLimitDto>) {
                    remoteLimits = value.associateBy { it.packageName }
                    childLimitsLoaded = true
                    familyLoading = false
                    coroutineScope.launch(Dispatchers.IO) {
                        repository.cacheLimits(account.id, value)
                        refreshApps()
                    }
                }

                override fun onError(message: String) {
                    familyLoading = false
                    childLimitsLoaded = false
                    familyError = message
                    coroutineScope.launch(Dispatchers.IO) {
                        // En cas de panne réseau, l’enfant garde les dernières limites synchronisées.
                        val cached = StopScrollDatabase.getInstance(context)
                            .familyLimitCacheDao()
                            .getForChild(account.id)
                        remoteLimits = cached.associate { limit ->
                            limit.packageName to AppLimitDto().also { dto ->
                                dto.setPackageName(limit.packageName)
                                dto.setAppName(limit.appName)
                                dto.setLimitMinutes(limit.limitMinutes)
                                dto.setLimited(limit.limited)
                            }
                        }
                        refreshApps()
                    }
                }
            })
        } else {
            children = emptyList()
            selectedChild = null
            remoteLimits = emptyMap()
            childLimitsLoaded = false
        }
    }

    LaunchedEffect(
        account?.id,
        accountRole,
        usageAccessEnabled,
        remoteLimits,
        childLimitsLoaded,
        scoreEvaluationTrigger
    ) {
        if (accountRole == AccountRole.CHILD && account != null &&
            usageAccessEnabled && childLimitsLoaded
        ) {
            val limitsByPackage = remoteLimits
                .filterValues { it.isLimited }
                .mapValues { it.value.limitMinutes }
            while (true) {
                val updatedScore = withContext(Dispatchers.IO) {
                    evaluateCompletedDays(context, account.id, limitsByPackage)
                }
                if (updatedScore != null) {
                    childScore = updatedScore
                    val dailyScores = withContext(Dispatchers.IO) {
                        getChildDailyScores(context, account.id)
                    }
                    if (dailyScores.isNotEmpty()) {
                        repository.syncMyScores(
                            dailyScores.map { DailyScoreRequest(it.date, it.points) },
                            object : ApiCallback<Void> {
                                override fun onSuccess(value: Void?) {
                                    scoreSyncError = null
                                }

                                override fun onError(message: String) {
                                    scoreSyncError = message
                                }
                            }
                        )
                    }
                }
                val nextDay = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 5)
                    set(Calendar.MILLISECOND, 0)
                }
                delay((nextDay.timeInMillis - System.currentTimeMillis()).coerceAtLeast(1_000L))
            }
        }
    }

    LaunchedEffect(selectedChild?.id, accountRole) {
        val child = selectedChild
        if (accountRole == AccountRole.PARENT && child != null) {
            familyLoading = true
            familyError = null
            childUsage = emptyList()
            childUsageLoading = true
            childUsageError = null
            repository.getChildUsage(
                child.id,
                currentUsageDate(),
                object : ApiCallback<List<ChildAppUsageDto>> {
                    override fun onSuccess(value: List<ChildAppUsageDto>) {
                        childUsage = value
                        childUsageLoading = false
                    }

                    override fun onError(message: String) {
                        childUsageLoading = false
                        childUsageError = message
                    }
                }
            )
            repository.getChildLimits(child.id, object : ApiCallback<List<AppLimitDto>> {
                override fun onSuccess(value: List<AppLimitDto>) {
                    remoteLimits = value.associateBy { it.packageName }
                    familyLoading = false
                    coroutineScope.launch(Dispatchers.IO) {
                        repository.cacheLimits(child.id, value)
                        refreshApps()
                    }
                }

                override fun onError(message: String) {
                    familyLoading = false
                    familyError = message
                    coroutineScope.launch(Dispatchers.IO) {
                        val cached = StopScrollDatabase.getInstance(context)
                            .familyLimitCacheDao()
                            .getForChild(child.id)
                        remoteLimits = cached.associate { limit ->
                            limit.packageName to AppLimitDto(
                                limit.packageName,
                                limit.appName,
                                limit.limitMinutes,
                                limit.limited
                            )
                        }
                        refreshApps()
                    }
                }
            })
            while (true) {
                delay(60_000L)
                repository.getChildUsage(
                    child.id,
                    currentUsageDate(),
                    object : ApiCallback<List<ChildAppUsageDto>> {
                        override fun onSuccess(value: List<ChildAppUsageDto>) {
                            childUsage = value
                            childUsageError = null
                        }

                        override fun onError(message: String) {
                            childUsageError = message
                        }
                    }
                )
            }
        } else if (accountRole == AccountRole.PARENT) {
            remoteLimits = emptyMap()
            childUsage = emptyList()
            childUsageLoading = false
            childUsageError = null
        }
    }

    val isParentMeView = accountRole == AccountRole.PARENT && parentBottomTab == "moi"
    val displayedApps = remember(accountRole, parentBottomTab, selectedChild?.id, appsList, remoteLimits, childUsage) {
        if (accountRole != AccountRole.PARENT) {
            appsList
        } else if (isParentMeView) {
            appsList
        } else if (selectedChild == null) {
            emptyList()
        } else {
            val localApps = appsList.associateBy { it.packageName }
            childUsage.map { usage ->
                val localApp = localApps[usage.packageName]
                val limit = remoteLimits[usage.packageName]
                AppLimitInfo(
                    packageName = usage.packageName,
                    appName = usage.appName,
                    icon = localApp?.icon,
                    limitMinutes = limit?.limitMinutes ?: localApp?.limitMinutes ?: 1,
                    isLimited = limit?.isLimited ?: false,
                    usageMillis = usage.usageMillis
                )
            }
        }
    }

    DisposableEffect(lifecycleOwner, refreshApps) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                appLimitAccessibilityEnabled = isAppLimitAccessibilityServiceEnabled(context)
                usageNotificationsEnabled = canPostUsageNotifications(context)
                refreshApps()
                scoreEvaluationTrigger += 1
                parentScoreRefreshTrigger += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("stopScroll") },
                actions = {
                    if (accountRole != AccountRole.PARENT &&
                        accountRole != AccountRole.NORMAL_USER
                    ) {
                        IconButton(onClick = onLogout) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = "Déconnexion"
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (accountRole == AccountRole.PARENT) {
                NavigationBar {
                    NavigationBarItem(
                        selected = parentBottomTab == "moi",
                        onClick = {
                            parentBottomTab = "moi"
                            selectedChild = null
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(0)
                            }
                        },
                        icon = { Icon(Icons.Default.Person, contentDescription = "Moi") },
                        label = { Text("Moi") }
                    )
                    NavigationBarItem(
                        selected = parentBottomTab == "enfants",
                        onClick = {
                            parentBottomTab = "enfants"
                            if (selectedChild == null) {
                                selectedChild = children.firstOrNull()
                            }
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(0)
                            }
                        },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_child_profile),
                                contentDescription = "Mes enfants"
                            )
                        },
                        label = { Text("Mes enfants") }
                    )
                    NavigationBarItem(
                        selected = false,
                        onClick = onNavigateToSettings,
                        icon = { Icon(Icons.Default.Info, contentDescription = "Paramètres") },
                        label = { Text("Paramètres") }
                    )
                }
            } else if (accountRole == AccountRole.NORMAL_USER && account != null) {
                NavigationBar {
                    NavigationBarItem(
                        selected = true,
                        onClick = {
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(0)
                            }
                        },
                        icon = { Icon(Icons.Default.Person, contentDescription = "Moi") },
                        label = { Text("Moi") }
                    )
                    NavigationBarItem(
                        selected = false,
                        onClick = onNavigateToSettings,
                        icon = { Icon(Icons.Default.Info, contentDescription = "Paramètres") },
                        label = { Text("Paramètres") }
                    )
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Text(
                    text = "Tableau de Bord & Limites",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Profil : ${accountRole.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (account == null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Mode invité",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Vous pouvez découvrir l’application, mais les commandes sont réservées aux comptes créés.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = onCreateAccount,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Créer un compte pour commander")
                            }
                        }
                    }
                }
            }

            if (accountRole == AccountRole.PARENT && parentBottomTab == "enfants") {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Comptes enfants",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Button(
                                onClick = {
                                    childFormError = null
                                    showAddChildDialog = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Ajouter un enfant")
                            }
                            if (children.isEmpty()) {
                                Text(
                                    text = if (familyLoading) {
                                        "Chargement des enfants…"
                                    } else {
                                        "Aucun compte enfant pour le moment."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                children.forEach { child ->
                                    OutlinedButton(
                                        onClick = { selectedChild = child },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.Start
                                        ) {
                                            Text(child.name)
                                            Text(
                                                child.email,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selectedChild?.id == child.id) {
                                            Text(
                                                "Sélectionné",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Sélectionnez un enfant pour gérer ses limites.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            familyError?.let { message ->
                                Text(
                                    text = message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            if (accountRole == AccountRole.PARENT &&
                parentBottomTab == "enfants" && children.isNotEmpty()
            ) {
                item {
                    Text(
                        text = "Points par enfant — 7 derniers jours",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(children, key = { "score-${it.id}" }) { child ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(child.name, style = MaterialTheme.typography.titleSmall)
                            when {
                                child.id in scoreLoadingIds -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .size(24.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                scoreErrorsById[child.id] != null -> {
                                    Text(
                                        "Impossible de charger le score : ${scoreErrorsById[child.id]}",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                childScoresById[child.id].isNullOrEmpty() -> {
                                    Text(
                                        "Aucun point enregistré pour le moment.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    ChildScoreChart(emptyList())
                                }
                                else -> ChildScoreChart(childScoresById[child.id].orEmpty())
                            }
                        }
                    }
                }
            }

            if (accountRole == AccountRole.CHILD) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Mon score", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "$childScore points",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Compte familial",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (account?.parentName != null) {
                                Text(
                                    text = "Compte enfant associé à ${account.parentName}.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            } else {
                                Text(
                                    text = "Aucun parent associé à ce compte.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            familyError?.let { message ->
                                Text(message, color = MaterialTheme.colorScheme.error)
                            }
                            scoreSyncError?.let { message ->
                                Text(message, color = MaterialTheme.colorScheme.error)
                            }
                            usageSyncError?.let { message ->
                                Text(message, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            if (accountRole != AccountRole.PARENT || isParentMeView) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Temps d’écran et blocage",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (usageAccessEnabled && appLimitAccessibilityEnabled) {
                                    "Le blocage est actif : une application limitée sera bloquée dès que sa durée quotidienne est atteinte."
                                } else if (!usageAccessEnabled) {
                                    "Autorisez l’accès au temps d’écran pour mesurer l’utilisation des applications."
                                } else {
                                    "Activez le service d’accessibilité StopScroll pour bloquer les applications limitées jusqu’à demain."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!usageAccessEnabled) {
                                Button(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Autoriser l’accès aux statistiques")
                                }
                            }
                            if (!appLimitAccessibilityEnabled) {
                                Button(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Activer le blocage des applications")
                                }
                            }
                            Text(
                                text = if (
                                    usageNotificationsEnabled &&
                                    usageAccessEnabled &&
                                    appLimitAccessibilityEnabled
                                ) {
                                    "Les alertes sont activées en arrière-plan à 80 % et lorsque la limite est atteinte."
                                } else if (!usageNotificationsEnabled) {
                                    "Autorisez les notifications pour recevoir les alertes en arrière-plan."
                                } else {
                                    "Les alertes en arrière-plan nécessitent l’accès aux statistiques et le service d’accessibilité."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!usageNotificationsEnabled) {
                                Button(
                                    onClick = {
                                        if (
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            notificationPermissionLauncher.launch(
                                                Manifest.permission.POST_NOTIFICATIONS
                                            )
                                        } else {
                                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            } else {
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            }
                                            context.startActivity(intent)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Autoriser les notifications")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isParentMeView) {
                        "Mes applications"
                    } else if (accountRole == AccountRole.PARENT && selectedChild != null) {
                        "Temps d’utilisation de ${selectedChild?.name}"
                    } else if (accountRole == AccountRole.CHILD) {
                        "Applications et temps d’utilisation"
                    } else {
                        "Applications & Limites individuelles"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (isParentMeView) {
                        "Limitez les applications utilisées sur votre propre téléphone."
                    } else if (accountRole == AccountRole.CHILD) {
                        "Consultation uniquement."
                    } else if (accountRole == AccountRole.PARENT && selectedChild == null) {
                        "Ajoutez un compte enfant pour gérer ses limites."
                    } else if (accountRole == AccountRole.PARENT) {
                        "Temps d’utilisation synchronisé depuis l’appareil de l’enfant."
                    } else {
                        "Sélectionnez une application pour régler sa limite quotidienne."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (accountRole == AccountRole.PARENT &&
                parentBottomTab == "enfants" && selectedChild != null
            ) {
                item {
                    when {
                        childUsageLoading -> Text(
                            "Chargement du temps d’utilisation…",
                            style = MaterialTheme.typography.bodySmall
                        )
                        childUsageError != null -> Text(
                            "Impossible de charger l’utilisation : $childUsageError",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        displayedApps.isEmpty() -> Text(
                            "Aucune application synchronisée. Ouvrez stopScroll sur l’appareil de l’enfant après avoir autorisé l’accès aux statistiques.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            items(displayedApps, key = { it.packageName }) { appInfo ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        appInfo.icon?.let { drawable ->
                            val bitmap = remember(drawable) { drawable.toBitmap() }
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = appInfo.appName,
                                modifier = Modifier.size(40.dp)
                            )
                        } ?: Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = appInfo.appName,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (
                                usageAccessEnabled ||
                                (accountRole == AccountRole.PARENT && selectedChild != null)
                            ) {
                                Text(
                                    text = "Utilisé aujourd’hui : ${formatUsage(appInfo.usageMillis)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (appInfo.isLimited) {
                                    val usedMinutes = ((appInfo.usageMillis + 59_999L) / 60_000L).toInt()
                                    val remainingMinutes = (appInfo.limitMinutes - usedMinutes).coerceAtLeast(0)
                                    Text(
                                        text = "Temps restant : $remainingMinutes min",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (remainingMinutes == 0) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                                    if (accountRole != AccountRole.CHILD) {
                                        val alertText = when {
                                            usedMinutes >= appInfo.limitMinutes ->
                                                "Limite atteinte. Fais une pause."
                                            usedMinutes * 100 >= appInfo.limitMinutes * 80 ->
                                                "Limite proche (80 % utilisée)."
                                            else -> null
                                        }
                                        alertText?.let { message ->
                                            Text(
                                                text = message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Autorisation d’accès requise pour afficher le temps.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (accountRole == AccountRole.CHILD) {
                                Text(
                                    text = if (appInfo.isLimited) {
                                        "Limite du parent : ${appInfo.limitMinutes} min/jour"
                                    } else {
                                        "Aucune limite définie par le parent"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (appInfo.isLimited) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            } else if (accountRole == AccountRole.NORMAL_USER || isParentMeView || selectedChild != null) {
                                Text(
                                    text = if (appInfo.isLimited) "Limité à ${appInfo.limitMinutes} min/jour" else "Pas de limite définie",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (appInfo.isLimited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = { selectedAppForLimit = appInfo },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(if (appInfo.isLimited) "Modifier la limite" else "Configurer une limite")
                                }
                            }
                        }

                    }
                }
            }

        }
    }

    if (showAddChildDialog && accountRole == AccountRole.PARENT) {
        AlertDialog(
            onDismissRequest = {
                if (!isCreatingChild) showAddChildDialog = false
            },
            title = { Text("Créer un compte enfant") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = childName,
                        onValueChange = { childName = it },
                        label = { Text("Nom de l’enfant") },
                        singleLine = true,
                        enabled = !isCreatingChild
                    )
                    OutlinedTextField(
                        value = childEmail,
                        onValueChange = { childEmail = it },
                        label = { Text("Adresse e-mail de connexion") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        enabled = !isCreatingChild
                    )
                    OutlinedTextField(
                        value = childPassword,
                        onValueChange = { childPassword = it },
                        label = { Text("Mot de passe (6 caractères minimum)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !isCreatingChild
                    )
                    childFormError?.let { message ->
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isCreatingChild,
                    onClick = {
                        when {
                            childName.isBlank() ->
                                childFormError = "Veuillez entrer le nom de l’enfant."
                            childEmail.isBlank() || !childEmail.contains("@") ->
                                childFormError = "Veuillez entrer une adresse e-mail valide."
                            childPassword.length < 6 ->
                                childFormError = "Le mot de passe doit contenir au moins 6 caractères."
                            else -> {
                                isCreatingChild = true
                                childFormError = null
                                repository.createChild(
                                    CreateChildRequest(
                                        childName.trim(),
                                        childEmail.trim(),
                                        childPassword
                                    ),
                                    object : ApiCallback<ChildDto> {
                                        override fun onSuccess(value: ChildDto) {
                                            isCreatingChild = false
                                            showAddChildDialog = false
                                            childName = ""
                                            childEmail = ""
                                            childPassword = ""
                                            children = (children.filterNot { it.id == value.id } + value)
                                                .sortedBy { it.name.lowercase() }
                                            selectedChild = value
                                            familyError = null
                                        }

                                        override fun onError(message: String) {
                                            isCreatingChild = false
                                            childFormError = message
                                        }
                                    }
                                )
                            }
                        }
                    }
                ) {
                    Text(if (isCreatingChild) "Création…" else "Créer le compte")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isCreatingChild,
                    onClick = { showAddChildDialog = false }
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    selectedAppForLimit?.let { app ->
        var isLimited by remember(app) { mutableStateOf(app.isLimited) }
        var limitMinutes by remember(app) { mutableFloatStateOf(app.limitMinutes.toFloat()) }

        AlertDialog(
            onDismissRequest = { selectedAppForLimit = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    app.icon?.let { drawable ->
                        val bitmap = remember(drawable) { drawable.toBitmap() }
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = app.appName,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Limite : ${app.appName}")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Activer la limite")
                        Switch(
                            checked = isLimited,
                            onCheckedChange = { isLimited = it }
                        )
                    }

                    if (isLimited) {
                        Column {
                            Text(
                                text = "Durée maximale : ${limitMinutes.toInt()} minutes / jour",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Slider(
                                value = limitMinutes,
                                onValueChange = { limitMinutes = it },
                                valueRange = 1f..180f,
                                steps = 178
                            )
                        }
                    }

                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        fun applySavedLimit(savedLimit: AppLimitDto?) {
                            familyLoading = false
                            familyError = null
                            remoteLimits = if (savedLimit == null) {
                                remoteLimits - app.packageName
                            } else {
                                remoteLimits + (savedLimit.packageName to savedLimit)
                            }
                            appsList = appsList.map { item ->
                                if (item.packageName == app.packageName) {
                                    item.copy(
                                        isLimited = savedLimit?.isLimited ?: false,
                                        limitMinutes = savedLimit?.limitMinutes ?: item.limitMinutes
                                    )
                                } else {
                                    item
                                }
                            }
                            val childId = selectedChild?.id
                            if (accountRole == AccountRole.PARENT && childId != null) {
                                coroutineScope.launch(Dispatchers.IO) {
                                    val dao = StopScrollDatabase.getInstance(context)
                                        .familyLimitCacheDao()
                                    if (savedLimit == null) {
                                        dao.delete(childId, app.packageName)
                                    } else {
                                        repository.cacheLimit(childId, savedLimit)
                                    }
                                }
                            }
                            if (
                                accountRole != AccountRole.CHILD &&
                                account != null &&
                                (accountRole != AccountRole.PARENT || parentBottomTab == "moi")
                            ) {
                                coroutineScope.launch(Dispatchers.IO) {
                                    val dao = StopScrollDatabase.getInstance(context)
                                        .appLimitCacheDao()
                                    if (savedLimit == null) {
                                        dao.delete(account.id, app.packageName)
                                    } else {
                                        val blockedDate = dao.getForAccount(account.id)
                                            .firstOrNull { it.packageName == savedLimit.packageName }
                                            ?.blockedDate
                                        dao.upsert(
                                            AppLimitCacheEntity(
                                                account.id,
                                                savedLimit.packageName,
                                                savedLimit.appName,
                                                savedLimit.limitMinutes,
                                                savedLimit.isLimited,
                                                System.currentTimeMillis(),
                                                blockedDate
                                            )
                                        )
                                    }
                                }
                            }
                            selectedAppForLimit = null
                        }

                        if (accountRole == AccountRole.PARENT && parentBottomTab == "enfants") {
                            val childId = selectedChild?.id
                            if (childId == null) {
                                familyError = "Choisissez d’abord un enfant."
                            } else {
                                familyLoading = true
                                if (isLimited) {
                                    repository.saveChildLimit(
                                        childId,
                                        AppLimitRequest(
                                            app.packageName,
                                            app.appName,
                                            limitMinutes.toInt(),
                                            true
                                        ),
                                        object : ApiCallback<AppLimitDto> {
                                            override fun onSuccess(value: AppLimitDto) {
                                                applySavedLimit(value)
                                            }

                                            override fun onError(message: String) {
                                                familyLoading = false
                                                familyError = message
                                            }
                                        }
                                    )
                                } else {
                                    repository.deleteChildLimit(
                                        childId,
                                        app.packageName,
                                        object : ApiCallback<Void> {
                                            override fun onSuccess(value: Void?) {
                                                applySavedLimit(null)
                                            }

                                            override fun onError(message: String) {
                                                familyLoading = false
                                                familyError = message
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            applySavedLimit(
                                if (isLimited) {
                                    AppLimitDto(
                                        app.packageName,
                                        app.appName,
                                        limitMinutes.toInt(),
                                        true
                                    )
                                } else {
                                    null
                                }
                            )
                        }
                    }
                ) {
                    Text(if (familyLoading) "Enregistrement…" else "Enregistrer")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedAppForLimit = null }) {
                    Text("Annuler")
                }
            }
        )
    }
}

private fun currentUsageDate(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun formatUsage(usageMillis: Long): String {
    val totalMinutes = usageMillis / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours == 0L) {
        "$minutes min"
    } else {
        "$hours h $minutes min"
    }
}

@Composable
private fun ChildScoreChart(scores: List<ChildScoreDto>) {
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val dayLabelFormat = remember { SimpleDateFormat("EEE", Locale.getDefault()) }
    val todayKey = dateFormat.format(Calendar.getInstance().time)
    val days = remember(scores, todayKey) {
        val scoresByDate = scores.associate { it.date to it.points }
        val firstDay = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -6)
        }
        (0..6).map { offset ->
            val date = (firstDay.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val dateKey = dateFormat.format(date.time)
            ScoreChartDay(
                label = dayLabelFormat.format(date.time),
                points = scoresByDate[dateKey] ?: 0
            )
        }
    }
    val maxPoints = (days.maxOfOrNull { it.points } ?: 0).coerceAtLeast(1)
    val chartHeight = 88.dp

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { day ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(day.points.toString(), style = MaterialTheme.typography.labelSmall)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val barHeight = if (day.points == 0) {
                        3.dp
                    } else {
                        chartHeight * (day.points.toFloat() / maxPoints)
                    }
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(barHeight)
                            .background(
                                if (day.points == 0) {
                                    MaterialTheme.colorScheme.outlineVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
                            )
                    )
                }
                Text(day.label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private data class ScoreChartDay(
    val label: String,
    val points: Int
)
