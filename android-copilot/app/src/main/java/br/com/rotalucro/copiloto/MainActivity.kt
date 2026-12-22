package br.com.rotalucro.copiloto

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var activeTab = 0 // 0=Home, 1=Copilot, 2=Finance, 3=Settings
    private var periodFilter = PeriodFilter.TODAY
    private var financeSubTab = 0 // 0=Rides, 1=Expenses, 2=Shifts

    private val ptBr = Locale("pt", "BR")

    private lateinit var tvLiveBadge: TextView
    private lateinit var tabHome: View
    private lateinit var tabCopilot: View
    private lateinit var tabFinance: View
    private lateinit var tabSettings: View

    // Home KPIs
    private lateinit var cardUpdateBanner: View
    private lateinit var tvUpdateTitle: TextView
    private lateinit var tvUpdateNotes: TextView
    private lateinit var btnUpdateNow: Button
    private var pendingUpdate: UpdateInfo? = null
    private lateinit var cardPowerHome: View
    private lateinit var dotPowerHome: View
    private lateinit var tvPowerTitle: TextView
    private lateinit var tvPowerSubtitle: TextView
    private lateinit var btnPowerHome: Button
    private lateinit var btnToggleCopilotTab: Button
    private lateinit var chipToday: TextView
    private lateinit var chipWeek: TextView
    private lateinit var chipMonth: TextView
    private lateinit var tvKpiNet: TextView
    private lateinit var pbGoal: ProgressBar
    private lateinit var tvGoalLabel: TextView
    private lateinit var tvKpiRev: TextView
    private lateinit var tvKpiExp: TextView
    private lateinit var tvKpiKm: TextView
    private lateinit var tvKpiPerKm: TextView
    private lateinit var tvKpiPerHour: TextView
    private lateinit var tvKpiRides: TextView
    private lateinit var barChart: MiniBarChartView
    private lateinit var tvCostBadge: TextView

    // Copilot
    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvDiag: TextView
    private lateinit var containerDetected: LinearLayout

    // Finance
    private lateinit var subRides: TextView
    private lateinit var subExpenses: TextView
    private lateinit var subShifts: TextView
    private lateinit var tvFinanceSubtitle: TextView
    private lateinit var containerFinance: LinearLayout

    // Settings
    private lateinit var etGreenKm: EditText
    private lateinit var etYellowKm: EditText
    private lateinit var etGreenHour: EditText
    private lateinit var etYellowHour: EditText
    private lateinit var etMinRating: EditText
    private lateinit var etDailyGoal: EditText
    private lateinit var etCostKm: EditText
    private lateinit var etVehicle: EditText
    private lateinit var cbAutoCost: CheckBox
    private lateinit var cbAutoLog: CheckBox
    private lateinit var cbOcrEnabled: CheckBox
    private lateinit var cbChime: CheckBox
    private lateinit var cbWaze: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root_main)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        bindViews()
        setupNavigation()
        setupActions()
        loadPrefsIntoForm()
        switchTab(0)
        syncStandbyBadgeService()
        checkForUpdates(manual = false)
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    private fun bindViews() {
        tvLiveBadge = findViewById(R.id.tv_live_badge)
        tabHome = findViewById(R.id.tab_home)
        tabCopilot = findViewById(R.id.tab_copilot)
        tabFinance = findViewById(R.id.tab_finance)
        tabSettings = findViewById(R.id.tab_settings)

        cardUpdateBanner = findViewById(R.id.card_update_banner)
        tvUpdateTitle = findViewById(R.id.tv_update_title)
        tvUpdateNotes = findViewById(R.id.tv_update_notes)
        btnUpdateNow = findViewById(R.id.btn_update_now)
        cardPowerHome = findViewById(R.id.card_power_home)
        dotPowerHome = findViewById(R.id.dot_power_home)
        tvPowerTitle = findViewById(R.id.tv_power_title)
        tvPowerSubtitle = findViewById(R.id.tv_power_subtitle)
        btnPowerHome = findViewById(R.id.btn_power_home)
        btnToggleCopilotTab = findViewById(R.id.btn_toggle_copilot_tab)
        chipToday = findViewById(R.id.chip_today)
        chipWeek = findViewById(R.id.chip_week)
        chipMonth = findViewById(R.id.chip_month)
        tvKpiNet = findViewById(R.id.tv_kpi_net)
        pbGoal = findViewById(R.id.pb_goal)
        tvGoalLabel = findViewById(R.id.tv_goal_label)
        tvKpiRev = findViewById(R.id.tv_kpi_rev)
        tvKpiExp = findViewById(R.id.tv_kpi_exp)
        tvKpiKm = findViewById(R.id.tv_kpi_km)
        tvKpiPerKm = findViewById(R.id.tv_kpi_per_km)
        tvKpiPerHour = findViewById(R.id.tv_kpi_per_hour)
        tvKpiRides = findViewById(R.id.tv_kpi_rides)
        barChart = findViewById(R.id.bar_chart_7d)
        tvCostBadge = findViewById(R.id.tv_cost_badge)

        tvOverlayStatus = findViewById(R.id.tv_overlay_status)
        tvAccessibilityStatus = findViewById(R.id.tv_accessibility_status)
        tvDiag = findViewById(R.id.tv_diag)
        containerDetected = findViewById(R.id.container_detected_offers)

        subRides = findViewById(R.id.sub_rides)
        subExpenses = findViewById(R.id.sub_expenses)
        subShifts = findViewById(R.id.sub_shifts)
        tvFinanceSubtitle = findViewById(R.id.tv_finance_subtitle)
        containerFinance = findViewById(R.id.container_finance_list)

        etGreenKm = findViewById(R.id.et_green_km)
        etYellowKm = findViewById(R.id.et_yellow_km)
        etGreenHour = findViewById(R.id.et_green_hour)
        etYellowHour = findViewById(R.id.et_yellow_hour)
        etMinRating = findViewById(R.id.et_min_rating)
        etDailyGoal = findViewById(R.id.et_daily_goal)
        etCostKm = findViewById(R.id.et_cost_km)
        etVehicle = findViewById(R.id.et_vehicle)
        cbAutoCost = findViewById(R.id.cb_auto_cost)
        cbAutoLog = findViewById(R.id.cb_auto_log)
        cbOcrEnabled = findViewById(R.id.cb_ocr_enabled)
        cbChime = findViewById(R.id.cb_chime)
        cbWaze = findViewById(R.id.cb_waze)
    }

    private fun setupNavigation() {
        findViewById<View>(R.id.nav_home).setOnClickListener { switchTab(0) }
        findViewById<View>(R.id.nav_copilot).setOnClickListener { switchTab(1) }
        findViewById<View>(R.id.nav_finance).setOnClickListener { switchTab(2) }
        findViewById<View>(R.id.nav_settings).setOnClickListener { switchTab(3) }

        chipToday.setOnClickListener { setPeriod(PeriodFilter.TODAY) }
        chipWeek.setOnClickListener { setPeriod(PeriodFilter.WEEK) }
        chipMonth.setOnClickListener { setPeriod(PeriodFilter.MONTH) }

        subRides.setOnClickListener { setFinanceSubTab(0) }
        subExpenses.setOnClickListener { setFinanceSubTab(1) }
        subShifts.setOnClickListener { setFinanceSubTab(2) }
    }

    private fun setupActions() {
        // Ligar / Desligar copiloto
        btnPowerHome.setOnClickListener { toggleCopilot() }
        btnToggleCopilotTab.setOnClickListener { toggleCopilot() }

        // Quick actions (Home)
        findViewById<Button>(R.id.btn_quick_ride).setOnClickListener { showAddRideDialog() }
        findViewById<Button>(R.id.btn_quick_expense).setOnClickListener { showAddExpenseDialog() }
        findViewById<Button>(R.id.btn_quick_shift).setOnClickListener { showAddShiftDialog() }

        // Finance add button
        findViewById<Button>(R.id.btn_finance_add).setOnClickListener {
            when (financeSubTab) {
                0 -> showAddRideDialog()
                1 -> showAddExpenseDialog()
                else -> showAddShiftDialog()
            }
        }

        // Permissions
        findViewById<Button>(R.id.btn_grant_overlay).setOnClickListener {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
        findViewById<Button>(R.id.btn_grant_accessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btn_battery_settings).setOnClickListener {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        // Test overlay samples (exatos dos prints enviados!)
        findViewById<Button>(R.id.btn_test_99).setOnClickListener {
            testSampleOffer("99", 23.40, 14.2, 32, 5.00)
        }
        findViewById<Button>(R.id.btn_test_indrive).setOnClickListener {
            testSampleOffer("inDrive", 10.00, 1.51, 5, 4.34)
        }
        findViewById<Button>(R.id.btn_test_uber).setOnClickListener {
            testSampleOffer("Uber", 18.50, 13.6, 35, 4.95)
        }
        findViewById<Button>(R.id.btn_hide_overlay).setOnClickListener {
            startService(
                Intent(this, FloatingOverlayService::class.java).apply {
                    action = FloatingOverlayService.ACTION_HIDE_OVERLAY
                }
            )
        }
        findViewById<Button>(R.id.btn_copy_diag).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("RotaLucro Diagnóstico", tvDiag.text.toString())
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "Diagnóstico copiado!", Toast.LENGTH_SHORT).show()
        }

        // Settings save / export / web
        findViewById<Button>(R.id.btn_save_prefs).setOnClickListener {
            PrefsStore.save(this, readFormPrefs())
            Toast.makeText(this, "Metas e preferências salvas!", Toast.LENGTH_SHORT).show()
            refreshHome()
        }
        btnUpdateNow.setOnClickListener {
            pendingUpdate?.let { openExternalUrl(it.downloadUrl) }
        }
        val btnCheckUpdate = findViewById<Button>(R.id.btn_check_update)
        btnCheckUpdate.text = "Verificar atualização do app (v${currentVersionName()})"
        btnCheckUpdate.setOnClickListener {
            Toast.makeText(this, "Verificando nova versão...", Toast.LENGTH_SHORT).show()
            checkForUpdates(manual = true)
        }
        findViewById<Button>(R.id.btn_export_csv).setOnClickListener { shareCsvReport() }
        findViewById<Button>(R.id.btn_open_web).setOnClickListener {
            openExternalUrl(WEB_DASHBOARD_URL)
        }
    }

    private fun currentVersionName(): String {
        return try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "2.3.0"
        } catch (_: Exception) {
            "2.3.0"
        }
    }

    private fun toggleCopilot() {
        val next = !PrefsStore.load(this).copilotEnabled
        PrefsStore.setCopilotEnabled(this, next)
        if (next) {
            val overlayOk = Settings.canDrawOverlays(this)
            val accessOk = isAccessibilityEnabled()
            syncStandbyBadgeService()
            if (!overlayOk || !accessOk) {
                switchTab(1)
                Toast.makeText(this, "Ative as permissões abaixo para monitorar.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "RotaLucro LIGADO! Monitorando corridas.", Toast.LENGTH_SHORT).show()
            }
        } else {
            syncStandbyBadgeService()
            Toast.makeText(this, "RotaLucro DESLIGADO.", Toast.LENGTH_SHORT).show()
        }
        refreshAll()
    }

    private fun syncStandbyBadgeService() {
        val enabled = PrefsStore.load(this).copilotEnabled
        val overlayOk = Settings.canDrawOverlays(this)
        try {
            if (enabled && overlayOk) {
                val intent = Intent(this, FloatingOverlayService::class.java).apply {
                    action = FloatingOverlayService.ACTION_START_STANDBY
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
            } else {
                val stopIntent = Intent(this, FloatingOverlayService::class.java).apply {
                    action = FloatingOverlayService.ACTION_STOP_SERVICE
                }
                startService(stopIntent)
            }
        } catch (_: Exception) {
        }
    }

    private fun checkForUpdates(manual: Boolean) {
        UpdateChecker.checkAsync(currentVersionName()) { info, failed ->
            if (isFinishing || isDestroyed) return@checkAsync
            if (info != null) {
                pendingUpdate = info
                tvUpdateTitle.text = "Nova versão disponível (${info.versionTag})"
                tvUpdateNotes.text = info.releaseNotes.ifEmpty {
                    "Toque abaixo para baixar e instalar como atualização (sem perder seus dados)."
                }
                cardUpdateBanner.visibility = View.VISIBLE
                if (manual) {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Atualização disponível: ${info.versionTag}")
                        .setMessage(tvUpdateNotes.text)
                        .setPositiveButton("Atualizar agora") { _, _ -> openExternalUrl(info.downloadUrl) }
                        .setNegativeButton("Depois", null)
                        .show()
                }
            } else if (manual) {
                val msg = if (failed) {
                    "Sem conexão para verificar agora."
                } else {
                    "Você já está na versão mais recente (v${currentVersionName()})."
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "Não foi possível abrir o navegador.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun testSampleOffer(platform: String, fare: Double, km: Double, min: Int, rating: Double) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Ative primeiro a janela flutuante.", Toast.LENGTH_LONG).show()
            return
        }
        val prefs = currentEffectivePrefs()
        val offer = RideOfferParser.evaluate(platform, fare, km, min, rating, prefs)
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_SHOW_OFFER
            putExtra(FloatingOverlayService.EXTRA_OFFER, offer)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun switchTab(tab: Int) {
        activeTab = tab
        tabHome.visibility = if (tab == 0) View.VISIBLE else View.GONE
        tabCopilot.visibility = if (tab == 1) View.VISIBLE else View.GONE
        tabFinance.visibility = if (tab == 2) View.VISIBLE else View.GONE
        tabSettings.visibility = if (tab == 3) View.VISIBLE else View.GONE

        val activeColor = Color.parseColor("#A3E635")
        val inactiveColor = Color.parseColor("#94A3B8")
        val items = listOf(
            Triple(R.id.icon_nav_home, R.id.lbl_nav_home, 0),
            Triple(R.id.icon_nav_copilot, R.id.lbl_nav_copilot, 1),
            Triple(R.id.icon_nav_finance, R.id.lbl_nav_finance, 2),
            Triple(R.id.icon_nav_settings, R.id.lbl_nav_settings, 3)
        )
        for ((iconId, lblId, idx) in items) {
            val c = if (idx == tab) activeColor else inactiveColor
            ImageViewCompat.setImageTintList(findViewById<ImageView>(iconId), ColorStateList.valueOf(c))
            findViewById<TextView>(lblId).setTextColor(c)
        }
        refreshAll()
    }

    private fun setPeriod(p: PeriodFilter) {
        periodFilter = p
        styleChip(chipToday, p == PeriodFilter.TODAY)
        styleChip(chipWeek, p == PeriodFilter.WEEK)
        styleChip(chipMonth, p == PeriodFilter.MONTH)
        refreshHome()
    }

    private fun setFinanceSubTab(idx: Int) {
        financeSubTab = idx
        styleChip(subRides, idx == 0)
        styleChip(subExpenses, idx == 1)
        styleChip(subShifts, idx == 2)
        refreshFinance()
    }

    private fun styleChip(view: TextView, active: Boolean) {
        view.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_inactive)
        view.setTextColor(Color.parseColor(if (active) "#0B0F14" else "#94A3B8"))
    }

    private fun refreshAll() {
        refreshPermissionStatus()
        refreshHome()
        refreshCopilot()
        refreshFinance()
    }

    private fun currentEffectivePrefs(): CopilotPrefs {
        val base = PrefsStore.load(this)
        val eff = FinanceCalculator.effectiveCostPerKm(
            base,
            LocalDataStore.loadRides(this),
            LocalDataStore.loadExpenses(this),
            LocalDataStore.loadShifts(this)
        )
        return base.copy(costPerKm = eff)
    }

    private fun refreshPermissionStatus() {
        val enabled = PrefsStore.load(this).copilotEnabled
        val overlayOk = Settings.canDrawOverlays(this)
        val accessOk = isAccessibilityEnabled()
        val d = resources.displayMetrics.density

        tvOverlayStatus.text = if (overlayOk) "Janela flutuante: ATIVADA" else "Janela flutuante: PENDENTE"
        tvOverlayStatus.setTextColor(Color.parseColor(if (overlayOk) "#10B981" else "#FBBF24"))

        tvAccessibilityStatus.text = if (accessOk) "Leitura automática: ATIVADA" else "Leitura automática: PENDENTE"
        tvAccessibilityStatus.setTextColor(Color.parseColor(if (accessOk) "#10B981" else "#FBBF24"))

        val ready = enabled && overlayOk && accessOk && RideAccessibilityService.isConnected
        val activeStandby = enabled && overlayOk && accessOk

        // Card de confirmação visual na aba Início
        val dotColorHex = when {
            !enabled -> "#EF4444"
            ready || activeStandby -> "#A3E635"
            else -> "#FBBF24"
        }
        dotPowerHome.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(Color.parseColor(dotColorHex))
            setStroke((2f * d).toInt(), Color.parseColor(if (enabled && overlayOk && accessOk) "#33A3E635" else "#00000000"))
        }

        if (!enabled) {
            cardPowerHome.setBackgroundResource(R.drawable.bg_card)
            tvPowerTitle.text = "COPILOTO DESLIGADO"
            tvPowerTitle.setTextColor(Color.parseColor("#FCA5A5"))
            tvPowerSubtitle.text = "Pausado — não exibe ícone R nem lê corridas"
            btnPowerHome.text = "Ligar"
            btnPowerHome.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#A3E635"))
            btnPowerHome.setTextColor(Color.parseColor("#0B0F14"))

            btnToggleCopilotTab.text = "○ COPILOTO DESLIGADO — Toque para ligar"
            btnToggleCopilotTab.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E293B"))
            btnToggleCopilotTab.setTextColor(Color.parseColor("#FCA5A5"))
        } else if (overlayOk && accessOk) {
            cardPowerHome.setBackgroundResource(R.drawable.bg_card_emerald)
            tvPowerTitle.text = if (ready) "COPILOTO LIGADO" else "LIGADO · AGUARDANDO"
            tvPowerTitle.setTextColor(Color.parseColor("#A3E635"))
            tvPowerSubtitle.text = "Ícone R ativo sobre Uber, 99 e inDrive"
            btnPowerHome.text = "Desligar"
            btnPowerHome.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E293B"))
            btnPowerHome.setTextColor(Color.WHITE)

            btnToggleCopilotTab.text = "● COPILOTO LIGADO — Toque para desligar"
            btnToggleCopilotTab.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#10B981"))
            btnToggleCopilotTab.setTextColor(Color.parseColor("#0B0F14"))
        } else {
            cardPowerHome.setBackgroundResource(R.drawable.bg_card)
            tvPowerTitle.text = "LIGADO · FALTA PERMISSÃO"
            tvPowerTitle.setTextColor(Color.parseColor("#FBBF24"))
            tvPowerSubtitle.text = "Ative janela flutuante e acessibilidade em Copiloto"
            btnPowerHome.text = "Desligar"
            btnPowerHome.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E293B"))
            btnPowerHome.setTextColor(Color.WHITE)

            btnToggleCopilotTab.text = "● FALTA PERMISSÃO — Toque para pausar"
            btnToggleCopilotTab.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FBBF24"))
            btnToggleCopilotTab.setTextColor(Color.parseColor("#0B0F14"))
        }

        tvLiveBadge.text = when {
            !enabled -> "○ DESLIGADO"
            ready -> "● LIGADO"
            overlayOk && accessOk -> "● AGUARDANDO"
            else -> "● PENDENTE"
        }
        tvLiveBadge.setTextColor(
            Color.parseColor(
                when {
                    !enabled -> "#FCA5A5"
                    ready -> "#A3E635"
                    overlayOk && accessOk -> "#10B981"
                    else -> "#FBBF24"
                }
            )
        )
    }

    private fun refreshHome() {
        val prefs = PrefsStore.load(this)
        val rides = LocalDataStore.loadRides(this)
        val expenses = LocalDataStore.loadExpenses(this)
        val shifts = LocalDataStore.loadShifts(this)
        val s = FinanceCalculator.summarize(periodFilter, prefs, rides, expenses, shifts)

        tvKpiNet.text = formatBRL(s.netProfit)
        tvKpiNet.setTextColor(Color.parseColor(if (s.netProfit >= 0.0) "#FFFFFF" else "#FCA5A5"))
        pbGoal.progress = s.goalProgressPercent
        val target = when (periodFilter) {
            PeriodFilter.TODAY -> prefs.dailyGoal
            PeriodFilter.WEEK -> prefs.dailyGoal * 6.0
            PeriodFilter.MONTH -> prefs.dailyGoal * 22.0
        }
        tvGoalLabel.text = String.format(ptBr, "%d%% da meta (%s)", s.goalProgressPercent, formatBRL(target))

        tvKpiRev.text = formatBRL(s.revenue)
        tvKpiExp.text = formatBRL(s.expenses)
        tvKpiKm.text = String.format(ptBr, "%.1f km", s.totalKm)
        tvKpiPerKm.text = formatBRL(s.avgPerKm)
        tvKpiPerHour.text = formatBRL(s.avgPerHour)
        tvKpiRides.text = "${s.completedRides} / ${s.rejectedRides}"
        barChart.setData(s.dailySeries)

        val modeLabel = if (prefs.costMode == "auto") "automático" else "manual"
        tvCostBadge.text = String.format(
            ptBr,
            "Custo usado no copiloto: %s/km (%s) · %s",
            formatBRL(s.effectiveCostPerKm),
            modeLabel,
            if (prefs.vehicleLabel.isNotBlank()) prefs.vehicleLabel else "Configure seu veículo em Metas"
        )
    }

    private fun refreshCopilot() {
        val accessOk = isAccessibilityEnabled()
        tvDiag.text = PrefsStore.formatDiag(this, RideAccessibilityService.isConnected, accessOk)
        tvDiag.setTextColor(
            Color.parseColor(
                when {
                    RideAccessibilityService.isConnected -> "#A3E635"
                    accessOk -> "#FBBF24"
                    else -> "#FCA5A5"
                }
            )
        )
        containerDetected.removeAllViews()
        val history = PrefsStore.loadHistory(this)
        if (history.isEmpty()) {
            containerDetected.addView(emptyCard("Nenhuma oferta detectada ainda. Abra Uber, 99 ou inDrive."))
            return
        }
        for (item in history.take(15)) {
            containerDetected.addView(buildDetectedOfferCard(item))
        }
    }

    private fun buildDetectedOfferCard(item: DetectedOfferEntry): View {
        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding((13 * d).toInt(), (11 * d).toInt(), (13 * d).toInt(), (11 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dotColor = when (item.verdict) {
            "GREEN" -> "#10B981"
            "YELLOW" -> "#FBBF24"
            else -> "#EF4444"
        }
        val badge = TextView(this).apply {
            text = "${item.platform} · ${item.timeLabel}"
            setTextColor(Color.parseColor(dotColor))
            textSize = 11f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val fareView = TextView(this).apply {
            text = formatBRL(item.fare)
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
        topRow.addView(badge)
        topRow.addView(fareView)

        val metrics = TextView(this).apply {
            text = String.format(
                ptBr,
                "%.1f km · %d min · %s/km · %s/h · Líq. %s",
                item.totalKm,
                item.totalMinutes,
                formatBRL(item.pricePerKm),
                formatBRL(item.pricePerHour),
                formatBRL(item.netProfit)
            )
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            setPadding(0, (4 * d).toInt(), 0, (6 * d).toInt())
        }

        card.addView(topRow)
        card.addView(metrics)

        if (item.loggedStatus.isNotEmpty()) {
            val statusLbl = TextView(this).apply {
                text = if (item.loggedStatus == "completed") "✓ Salva como corrida feita" else "✕ Recusada / cancelada"
                setTextColor(Color.parseColor(if (item.loggedStatus == "completed") "#A3E635" else "#94A3B8"))
                textSize = 11f
            }
            card.addView(statusLbl)
        } else {
            val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val btnDone = Button(this).apply {
                text = "Feita"
                isAllCaps = false
                textSize = 11f
                setTextColor(Color.parseColor("#0B0F14"))
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#10B981"))
                layoutParams = LinearLayout.LayoutParams(0, (36 * d).toInt(), 1f)
                setOnClickListener {
                    LocalDataStore.addRide(
                        this@MainActivity,
                        RideEntry(
                            id = "ride_${System.currentTimeMillis()}",
                            date = FinanceCalculator.todayIso(),
                            platform = item.platform,
                            fare = item.fare,
                            distanceKm = item.totalKm,
                            durationMin = item.totalMinutes,
                            status = "completed",
                            note = "Via copiloto"
                        )
                    )
                    PrefsStore.markHistoryStatus(this@MainActivity, item.id, "completed")
                    Toast.makeText(this@MainActivity, "Corrida somada ao painel!", Toast.LENGTH_SHORT).show()
                    refreshAll()
                }
            }
            val btnRej = Button(this).apply {
                text = "Recusada"
                isAllCaps = false
                textSize = 11f
                setTextColor(Color.parseColor("#CBD5E1"))
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E293B"))
                layoutParams = LinearLayout.LayoutParams(0, (36 * d).toInt(), 1f).apply {
                    marginStart = (8 * d).toInt()
                }
                setOnClickListener {
                    LocalDataStore.addRide(
                        this@MainActivity,
                        RideEntry(
                            id = "ride_${System.currentTimeMillis()}",
                            date = FinanceCalculator.todayIso(),
                            platform = item.platform,
                            fare = item.fare,
                            distanceKm = item.totalKm,
                            durationMin = item.totalMinutes,
                            status = "rejected",
                            note = "Recusada no copiloto"
                        )
                    )
                    PrefsStore.markHistoryStatus(this@MainActivity, item.id, "rejected")
                    refreshAll()
                }
            }
            btnRow.addView(btnDone)
            btnRow.addView(btnRej)
            card.addView(btnRow)
        }
        return card
    }

    private fun refreshFinance() {
        containerFinance.removeAllViews()
        when (financeSubTab) {
            0 -> {
                val rides = LocalDataStore.loadRides(this)
                tvFinanceSubtitle.text = "${rides.size} corrida(s)"
                if (rides.isEmpty()) {
                    containerFinance.addView(emptyCard("Nenhuma corrida registrada. Toque em + Adicionar ou salve direto pelo Copiloto."))
                    return
                }
                for (r in rides) {
                    val statusTag = if (r.status == "completed") "Feita" else "Recusada"
                    containerFinance.addView(
                        buildLedgerCard(
                            title = "${r.platform} · $statusTag",
                            subtitle = String.format(ptBr, "%s · %.1f km · %d min%s", r.date, r.distanceKm, r.durationMin, if (r.note.isNotBlank()) " · ${r.note}" else ""),
                            valueText = formatBRL(r.fare),
                            valueColor = if (r.status == "completed") "#A3E635" else "#94A3B8"
                        ) {
                            confirmDelete("Excluir corrida?") {
                                LocalDataStore.deleteRide(this, r.id)
                                refreshAll()
                            }
                        }
                    )
                }
            }
            1 -> {
                val exps = LocalDataStore.loadExpenses(this)
                tvFinanceSubtitle.text = "${exps.size} despesa(s)"
                if (exps.isEmpty()) {
                    containerFinance.addView(emptyCard("Nenhuma despesa registrada (combustível, manutenção, lavagem...)."))
                    return
                }
                for (e in exps) {
                    containerFinance.addView(
                        buildLedgerCard(
                            title = e.category,
                            subtitle = "${e.date}${if (e.description.isNotBlank()) " · ${e.description}" else ""}",
                            valueText = "- ${formatBRL(e.amount)}",
                            valueColor = "#FCA5A5"
                        ) {
                            confirmDelete("Excluir despesa?") {
                                LocalDataStore.deleteExpense(this, e.id)
                                refreshAll()
                            }
                        }
                    )
                }
            }
            else -> {
                val shifts = LocalDataStore.loadShifts(this)
                tvFinanceSubtitle.text = "${shifts.size} turno(s)"
                if (shifts.isEmpty()) {
                    containerFinance.addView(emptyCard("Nenhum turno/odômetro registrado ainda."))
                    return
                }
                for (s in shifts) {
                    containerFinance.addView(
                        buildLedgerCard(
                            title = s.platform,
                            subtitle = "${s.date} · ${s.durationMin} min${if (s.notes.isNotBlank()) " · ${s.notes}" else ""}",
                            valueText = String.format(ptBr, "%.1f km", s.totalKm),
                            valueColor = "#38BDF8"
                        ) {
                            confirmDelete("Excluir turno?") {
                                LocalDataStore.deleteShift(this, s.id)
                                refreshAll()
                            }
                        }
                    )
                }
            }
        }
    }

    private fun buildLedgerCard(
        title: String,
        subtitle: String,
        valueText: String,
        valueColor: String,
        onDelete: () -> Unit
    ): View {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding((14 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        left.addView(TextView(this).apply {
            text = subtitle
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
        })
        val valTv = TextView(this).apply {
            text = valueText
            setTextColor(Color.parseColor(valueColor))
            textSize = 14f
            setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
        val delTv = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 15f
            setPadding((12 * d).toInt(), (6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
            setOnClickListener { onDelete() }
        }
        row.addView(left)
        row.addView(valTv)
        row.addView(delTv)
        return row
    }

    private fun emptyCard(message: String): View {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = message
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setBackgroundResource(R.drawable.bg_card)
            setPadding((16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt(), (18 * d).toInt())
            gravity = Gravity.CENTER
        }
    }

    private fun confirmDelete(title: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setMessage("Essa ação remove o registro do aparelho.")
            .setPositiveButton("Excluir") { _, _ -> onConfirm() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showAddRideDialog() {
        val layout = dialogContainer()
        val spPlat = darkSpinner(listOf("Uber", "99", "inDrive", "Particular"))
        val etFare = darkInput("Valor recebido (R$)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etKm = darkInput("Km total (busca + viagem)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etMin = darkInput("Duração em minutos", InputType.TYPE_CLASS_NUMBER)
        val etNote = darkInput("Bairro / observação (opcional)", InputType.TYPE_CLASS_TEXT)
        val cbRejected = CheckBox(this).apply {
            text = "Marcar como recusada"
            setTextColor(Color.WHITE)
        }
        layout.addView(spPlat)
        layout.addView(etFare)
        layout.addView(etKm)
        layout.addView(etMin)
        layout.addView(etNote)
        layout.addView(cbRejected)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Registrar corrida")
            .setView(layout)
            .setPositiveButton("Salvar") { _, _ ->
                val fare = parseDec(etFare.text.toString())
                val km = parseDec(etKm.text.toString()).coerceAtLeast(0.1)
                val min = etMin.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 10
                if (fare <= 0.0) {
                    Toast.makeText(this, "Informe um valor válido.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                LocalDataStore.addRide(
                    this,
                    RideEntry(
                        id = "ride_${System.currentTimeMillis()}",
                        date = FinanceCalculator.todayIso(),
                        platform = spPlat.selectedItem.toString(),
                        fare = fare,
                        distanceKm = km,
                        durationMin = min,
                        status = if (cbRejected.isChecked) "rejected" else "completed",
                        note = etNote.text.toString().trim()
                    )
                )
                refreshAll()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showAddExpenseDialog() {
        val layout = dialogContainer()
        val spCat = darkSpinner(
            listOf("Combustível", "Manutenção", "Lavagem", "Alimentação", "Aluguel", "Seguro", "Pedágio", "Outro")
        )
        val etVal = darkInput("Valor (R$)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etDesc = darkInput("Descrição (ex: posto, troca de óleo)", InputType.TYPE_CLASS_TEXT)
        layout.addView(spCat)
        layout.addView(etVal)
        layout.addView(etDesc)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Registrar despesa")
            .setView(layout)
            .setPositiveButton("Salvar") { _, _ ->
                val amount = parseDec(etVal.text.toString())
                if (amount <= 0.0) {
                    Toast.makeText(this, "Informe um valor válido.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                LocalDataStore.addExpense(
                    this,
                    ExpenseEntry(
                        id = "exp_${System.currentTimeMillis()}",
                        date = FinanceCalculator.todayIso(),
                        category = spCat.selectedItem.toString(),
                        amount = amount,
                        description = etDesc.text.toString().trim()
                    )
                )
                refreshAll()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showAddShiftDialog() {
        val layout = dialogContainer()
        val spPlat = darkSpinner(listOf("Uber / 99", "Uber", "99", "inDrive"))
        val etKm = darkInput("Km total rodado no turno", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etHours = darkInput("Minutos online (ex: 480 = 8h)", InputType.TYPE_CLASS_NUMBER)
        val etNote = darkInput("Observação (opcional)", InputType.TYPE_CLASS_TEXT)
        layout.addView(spPlat)
        layout.addView(etKm)
        layout.addView(etHours)
        layout.addView(etNote)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Registrar turno / odômetro")
            .setView(layout)
            .setPositiveButton("Salvar") { _, _ ->
                val km = parseDec(etKm.text.toString())
                val min = etHours.text.toString().toIntOrNull() ?: 0
                if (km <= 0.0 && min <= 0) {
                    Toast.makeText(this, "Informe km ou minutos do turno.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                LocalDataStore.addShift(
                    this,
                    ShiftEntry(
                        id = "shift_${System.currentTimeMillis()}",
                        date = FinanceCalculator.todayIso(),
                        platform = spPlat.selectedItem.toString(),
                        totalKm = km.coerceAtLeast(0.0),
                        durationMin = min.coerceAtLeast(0),
                        notes = etNote.text.toString().trim()
                    )
                )
                refreshAll()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun dialogContainer(): LinearLayout {
        val d = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121821"))
            setPadding((18 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), (8 * d).toInt())
        }
    }

    private fun darkSpinner(options: List<String>): Spinner {
        return Spinner(this).apply {
            val adp = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options)
            adapter = adp
        }
    }

    private fun darkInput(hintText: String, inputTypeFlag: Int): EditText {
        val d = resources.displayMetrics.density
        return EditText(this).apply {
            hint = hintText
            inputType = inputTypeFlag
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
        }
    }

    private fun loadPrefsIntoForm() {
        val p = PrefsStore.load(this)
        etGreenKm.setText(String.format(Locale.US, "%.2f", p.greenMinPerKm))
        etYellowKm.setText(String.format(Locale.US, "%.2f", p.yellowMinPerKm))
        etGreenHour.setText(String.format(Locale.US, "%.2f", p.greenMinPerHour))
        etYellowHour.setText(String.format(Locale.US, "%.2f", p.yellowMinPerHour))
        etMinRating.setText(String.format(Locale.US, "%.2f", p.minRating))
        etDailyGoal.setText(String.format(Locale.US, "%.2f", p.dailyGoal))
        etCostKm.setText(String.format(Locale.US, "%.2f", p.costPerKm))
        etVehicle.setText(p.vehicleLabel)
        cbAutoCost.isChecked = p.costMode == "auto"
        cbAutoLog.isChecked = p.autoLogEnabled
        cbOcrEnabled.isChecked = p.ocrEnabled
        cbChime.isChecked = p.chimeEnabled
        cbWaze.isChecked = p.preferredMapApp == "waze"
    }

    private fun readFormPrefs(): CopilotPrefs {
        val cur = PrefsStore.load(this)
        return cur.copy(
            greenMinPerKm = parseDec(etGreenKm.text.toString()).takeIf { it > 0 } ?: 2.0,
            yellowMinPerKm = parseDec(etYellowKm.text.toString()).takeIf { it > 0 } ?: 1.5,
            greenMinPerHour = parseDec(etGreenHour.text.toString()).takeIf { it > 0 } ?: 45.0,
            yellowMinPerHour = parseDec(etYellowHour.text.toString()).takeIf { it > 0 } ?: 32.0,
            minRating = parseDec(etMinRating.text.toString()).coerceIn(0.0, 5.0),
            dailyGoal = parseDec(etDailyGoal.text.toString()).takeIf { it > 0 } ?: 300.0,
            costPerKm = parseDec(etCostKm.text.toString()).coerceIn(0.0, 20.0),
            costMode = if (cbAutoCost.isChecked) "auto" else "manual",
            vehicleLabel = etVehicle.text.toString().trim(),
            chimeEnabled = cbChime.isChecked,
            autoLogEnabled = cbAutoLog.isChecked,
            ocrEnabled = cbOcrEnabled.isChecked,
            preferredMapApp = if (cbWaze.isChecked) "waze" else "google_maps"
        )
    }

    private fun shareCsvReport() {
        val csv = FinanceCalculator.buildCsv(
            LocalDataStore.loadRides(this),
            LocalDataStore.loadExpenses(this),
            LocalDataStore.loadShifts(this)
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "Relatório RotaLucro")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        startActivity(Intent.createChooser(send, "Exportar relatório CSV"))
    }

    private fun parseDec(raw: String): Double =
        raw.trim().replace(",", ".").toDoubleOrNull() ?: 0.0

    private fun formatBRL(v: Double): String =
        String.format(ptBr, "R$ %.2f", v)

    private fun isAccessibilityEnabled(): Boolean {
        val expected = "$packageName/${RideAccessibilityService::class.java.canonicalName}"
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    companion object {
        private const val WEB_DASHBOARD_URL =
            "https://ais-pre-n6josodqoujzo4q2uyjx5n-411006051149.us-west2.run.app"
    }
}
