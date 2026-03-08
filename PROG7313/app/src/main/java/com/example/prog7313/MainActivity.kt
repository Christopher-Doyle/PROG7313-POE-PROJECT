package com.example.prog7313

import android.app.DatePickerDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    // --- Custom Pie Chart View ---
    class SimplePieView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
    ) : View(context, attrs, defStyleAttr) {

        private var data: Map<String, Double> = emptyMap()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val colors = listOf(
            Color.parseColor("#FF6200EE"),
            Color.parseColor("#FF03DAC5"),
            Color.parseColor("#FFFF0266"),
            Color.parseColor("#FF4CAF50"),
            Color.parseColor("#FFFFC107"),
            Color.parseColor("#FF2196F3")
        )

        fun setData(newData: Map<String, Double>) {
            data = newData
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (data.isEmpty()) return

            val total = data.values.sum()
            if (total == 0.0) return

            val size = min(width, height).toFloat()
            val padding = 20f
            rect.set(padding, padding, size - padding, size - padding)

            var startAngle = -90f
            var colorIndex = 0

            for ((_, value) in data) {
                val sweepAngle = (value / total * 360).toFloat()
                paint.color = colors[colorIndex % colors.size]
                canvas.drawArc(rect, startAngle, sweepAngle, true, paint)
                startAngle += sweepAngle
                colorIndex++
            }
        }
    }

    // --- Database ---
    class DBHelper(context: Context) : SQLiteOpenHelper(context, "ExpenseDB", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE users (id INTEGER PRIMARY KEY, username TEXT, password TEXT)")
            db.execSQL("CREATE TABLE categories (id INTEGER PRIMARY KEY, name TEXT, max_limit REAL)")
            db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY, amount REAL, date LONG, description TEXT, category_id INTEGER, image_uri TEXT)")
            db.execSQL("CREATE TABLE settings (setting_key TEXT PRIMARY KEY, setting_value TEXT)")

            db.execSQL("INSERT INTO categories (name, max_limit) VALUES ('Groceries', 500)")
            db.execSQL("INSERT INTO categories (name, max_limit) VALUES ('Transport', 200)")
            db.execSQL("INSERT INTO categories (name, max_limit) VALUES ('Entertainment', 150)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS users")
            db.execSQL("DROP TABLE IF EXISTS categories")
            db.execSQL("DROP TABLE IF EXISTS expenses")
            db.execSQL("DROP TABLE IF EXISTS settings")
            onCreate(db)
        }
    }

    // --- Data Classes ---
    data class Expense(val id: Int, val amount: Double, val date: Long, val desc: String, val catName: String, val imgUri: String?)
    data class Category(val id: Int, val name: String, val limit: Double) {
        override fun toString(): String = name
    }

    // --- Variables ---
    private lateinit var dbHelper: DBHelper
    private var currentUserId: Int = -1
    private var selectedDateInMillis: Long = System.currentTimeMillis()
    private var selectedImageUri: Uri? = null

    // UI Elements
    private lateinit var layoutLogin: LinearLayout
    private lateinit var layoutAppContent: LinearLayout
    private lateinit var viewDashboard: ScrollView
    private lateinit var viewAddExpense: ScrollView
    private lateinit var viewHistory: LinearLayout
    private lateinit var viewSettings: ScrollView
    private lateinit var tvHeaderTitle: TextView
    private lateinit var rvExpenses: RecyclerView
    private lateinit var spinnerCategories: Spinner
    private lateinit var ivPreview: ImageView
    private lateinit var graphContainer: LinearLayout
    private lateinit var layoutCategoryProgress: LinearLayout
    private lateinit var pieChartContainer: LinearLayout
    private lateinit var tvLeftover: TextView

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                selectedImageUri = uri
                ivPreview.setImageURI(uri)
            } catch (e: Exception) {
                selectedImageUri = uri
                ivPreview.setImageURI(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dbHelper = DBHelper(this)

        layoutLogin = findViewById(R.id.layoutLogin)
        layoutAppContent = findViewById(R.id.layoutAppContent)
        viewDashboard = findViewById(R.id.viewDashboard)
        viewAddExpense = findViewById(R.id.viewAddExpense)
        viewHistory = findViewById(R.id.viewHistory)
        viewSettings = findViewById(R.id.viewSettings)
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle)
        rvExpenses = findViewById(R.id.rvExpenses)
        spinnerCategories = findViewById(R.id.spinnerCategories)
        ivPreview = findViewById(R.id.ivPreview)
        graphContainer = findViewById(R.id.graphContainer)
        layoutCategoryProgress = findViewById(R.id.layoutCategoryProgress)
        pieChartContainer = findViewById(R.id.pieChartContainer)
        tvLeftover = findViewById(R.id.tvLeftover)

        rvExpenses.layoutManager = LinearLayoutManager(this)

        setupLogin()
        setupNavigation()
        setupAddExpense()
        setupSettings()
        setupHistory()
    }

    private fun setupLogin() {
        findViewById<Button>(R.id.btnLogin).setOnClickListener {
            val user = findViewById<EditText>(R.id.etUsername).text.toString()
            val pass = findViewById<EditText>(R.id.etPassword).text.toString()

            if (user.isNotEmpty() && pass.isNotEmpty()) {
                val db = dbHelper.writableDatabase
                val cursor = db.rawQuery("SELECT * FROM users WHERE username=?", arrayOf(user))
                if (cursor.moveToFirst()) {
                    val passIndex = cursor.getColumnIndex("password")
                    val idIndex = cursor.getColumnIndex("id")
                    if(passIndex >= 0) {
                        val storedPass = cursor.getString(passIndex)
                        if (storedPass == pass) {
                            currentUserId = cursor.getInt(idIndex)
                            showAppContent()
                        } else {
                            Toast.makeText(this, R.string.toast_wrong_pass, Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    val values = ContentValues().apply {
                        put("username", user)
                        put("password", pass)
                    }
                    val id = db.insert("users", null, values)
                    currentUserId = id.toInt()
                    Toast.makeText(this, R.string.toast_registered, Toast.LENGTH_SHORT).show()
                    showAppContent()
                }
                cursor.close()
            }
        }
    }

    private fun showAppContent() {
        layoutLogin.visibility = View.GONE
        layoutAppContent.visibility = View.VISIBLE
        refreshDashboard()
    }

    private fun setupNavigation() {
        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            layoutAppContent.visibility = View.GONE
            layoutLogin.visibility = View.VISIBLE
            currentUserId = -1
            findViewById<EditText>(R.id.etUsername).text.clear()
            findViewById<EditText>(R.id.etPassword).text.clear()
        }

        val navListener = View.OnClickListener { view ->
            viewDashboard.visibility = View.GONE
            viewAddExpense.visibility = View.GONE
            viewHistory.visibility = View.GONE
            viewSettings.visibility = View.GONE

            when (view.id) {
                R.id.navDashboard -> {
                    viewDashboard.visibility = View.VISIBLE
                    tvHeaderTitle.setText(R.string.nav_home)
                    refreshDashboard()
                }
                R.id.navAdd -> {
                    viewAddExpense.visibility = View.VISIBLE
                    tvHeaderTitle.setText(R.string.nav_add)
                    loadCategoriesSpinner()
                }
                R.id.navHistory -> {
                    viewHistory.visibility = View.VISIBLE
                    tvHeaderTitle.setText(R.string.nav_list)
                    loadExpensesList()
                }
                R.id.navSettings -> {
                    viewSettings.visibility = View.VISIBLE
                    tvHeaderTitle.setText(R.string.nav_budget)
                }
            }
        }

        findViewById<Button>(R.id.navDashboard).setOnClickListener(navListener)
        findViewById<Button>(R.id.navAdd).setOnClickListener(navListener)
        findViewById<Button>(R.id.navHistory).setOnClickListener(navListener)
        findViewById<Button>(R.id.navSettings).setOnClickListener(navListener)
    }

    private fun setupAddExpense() {
        findViewById<Button>(R.id.btnPickDate).setOnClickListener {
            val c = Calendar.getInstance()
            DatePickerDialog(this, { _, year, month, day ->
                val cal = Calendar.getInstance()
                cal.set(year, month, day)
                selectedDateInMillis = cal.timeInMillis
                findViewById<TextView>(R.id.tvSelectedDate).text = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(cal.time)
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
        }

        findViewById<Button>(R.id.btnAttachPhoto).setOnClickListener {
            pickImageLauncher.launch(arrayOf("image/*"))
        }

        findViewById<Button>(R.id.btnSaveExpense).setOnClickListener {
            val amountStr = findViewById<EditText>(R.id.etExpenseAmount).text.toString()
            val desc = findViewById<EditText>(R.id.etExpenseDesc).text.toString()
            val catObj = spinnerCategories.selectedItem as? Category

            if (amountStr.isNotEmpty() && catObj != null) {
                val db = dbHelper.writableDatabase
                val values = ContentValues().apply {
                    put("amount", amountStr.toDouble())
                    put("description", desc)
                    put("date", selectedDateInMillis)
                    put("category_id", catObj.id)
                    put("image_uri", selectedImageUri?.toString())
                }
                db.insert("expenses", null, values)
                Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show()

                findViewById<EditText>(R.id.etExpenseAmount).text.clear()
                findViewById<EditText>(R.id.etExpenseDesc).text.clear()
                ivPreview.setImageResource(android.R.drawable.ic_menu_gallery)
                selectedImageUri = null
            } else {
                Toast.makeText(this, R.string.toast_enter_details, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadCategoriesSpinner() {
        val categories = mutableListOf<Category>()
        val db = dbHelper.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM categories", null)
        while (cursor.moveToNext()) {
            categories.add(Category(
                cursor.getInt(0),
                cursor.getString(1),
                cursor.getDouble(2)
            ))
        }
        cursor.close()

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, categories)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerCategories.adapter = adapter
    }

    private var filterStartDate: Long = 0
    private var filterEndDate: Long = Long.MAX_VALUE

    private fun setupHistory() {
        findViewById<Button>(R.id.btnFilterDate).setOnClickListener {
            if (filterStartDate == 0L) {
                val cal = Calendar.getInstance()
                cal.add(Calendar.DAY_OF_YEAR, -30)
                filterStartDate = cal.timeInMillis
                findViewById<Button>(R.id.btnFilterDate).setText(R.string.btn_last_30)
            } else {
                filterStartDate = 0L
                findViewById<Button>(R.id.btnFilterDate).setText(R.string.btn_filter)
            }
            loadExpensesList()
        }

        findViewById<Button>(R.id.btnClearFilter).setOnClickListener {
            filterStartDate = 0L
            findViewById<Button>(R.id.btnFilterDate).setText(R.string.btn_filter)
            loadExpensesList()
        }
    }

    private fun loadExpensesList() {
        val expenses = mutableListOf<Expense>()
        val db = dbHelper.readableDatabase
        val cursor = db.rawQuery("""
            SELECT e.id, e.amount, e.date, e.description, c.name, e.image_uri 
            FROM expenses e 
            JOIN categories c ON e.category_id = c.id
            WHERE e.date >= ? AND e.date <= ?
            ORDER BY e.date DESC
        """, arrayOf(filterStartDate.toString(), filterEndDate.toString()))

        while (cursor.moveToNext()) {
            expenses.add(Expense(
                cursor.getInt(0),
                cursor.getDouble(1),
                cursor.getLong(2),
                cursor.getString(3),
                cursor.getString(4),
                cursor.getString(5)
            ))
        }
        cursor.close()
        rvExpenses.adapter = ExpenseAdapter(expenses) { imgUri ->
            if (imgUri != null) {
                val builder = AlertDialog.Builder(this)
                val imgView = ImageView(this)
                try {
                    imgView.setImageURI(Uri.parse(imgUri))
                } catch (e: Exception) {
                    Toast.makeText(this, R.string.toast_load_error, Toast.LENGTH_SHORT).show()
                }
                builder.setView(imgView)
                builder.setPositiveButton(R.string.btn_close, null)
                builder.show()
            } else {
                Toast.makeText(this, R.string.toast_no_receipt, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupSettings() {
        findViewById<Button>(R.id.btnAddCategory).setOnClickListener {
            val name = findViewById<EditText>(R.id.etNewCatName).text.toString()
            val limitStr = findViewById<EditText>(R.id.etNewCatLimit).text.toString()
            if(name.isNotEmpty() && limitStr.isNotEmpty()) {
                val db = dbHelper.writableDatabase
                val categoryValues = ContentValues().apply {
                    put("name", name)
                    put("max_limit", limitStr.toDouble())
                }
                db.insert("categories", null, categoryValues)
                Toast.makeText(this, R.string.toast_cat_added, Toast.LENGTH_SHORT).show()
                findViewById<EditText>(R.id.etNewCatName).text.clear()
                findViewById<EditText>(R.id.etNewCatLimit).text.clear()
            }
        }

        findViewById<Button>(R.id.btnSetTotalGoal).setOnClickListener {
            val goal = findViewById<EditText>(R.id.etTotalBudgetGoal).text.toString()
            val income = findViewById<EditText>(R.id.etIncome).text.toString()

            val db = dbHelper.writableDatabase
            if (goal.isNotEmpty()) {
                val content = ContentValues().apply {
                    put("setting_key", "TOTAL_GOAL")
                    put("setting_value", goal)
                }
                db.replace("settings", null, content)
            }
            if (income.isNotEmpty()) {
                val content = ContentValues().apply {
                    put("setting_key", "INCOME")
                    put("setting_value", income)
                }
                db.replace("settings", null, content)
            }
            Toast.makeText(this, R.string.toast_goal_updated, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshDashboard() {
        val db = dbHelper.readableDatabase

        var totalGoal = 1000.0
        var income = 0.0

        val goalCursor = db.rawQuery("SELECT setting_value FROM settings WHERE setting_key='TOTAL_GOAL'", null)
        if (goalCursor.moveToFirst()) {
            val v = goalCursor.getString(0)
            if(!v.isNullOrEmpty()) totalGoal = v.toDoubleOrNull() ?: 1000.0
        }
        goalCursor.close()

        val incomeCursor = db.rawQuery("SELECT setting_value FROM settings WHERE setting_key='INCOME'", null)
        if (incomeCursor.moveToFirst()) {
            val v = incomeCursor.getString(0)
            if(!v.isNullOrEmpty()) income = v.toDoubleOrNull() ?: 0.0
        }
        incomeCursor.close()

        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val startMonth = cal.timeInMillis

        var totalSpent = 0.0
        val sumCursor = db.rawQuery("SELECT SUM(amount) FROM expenses WHERE date >= ?", arrayOf(startMonth.toString()))
        if(sumCursor.moveToFirst()) totalSpent = sumCursor.getDouble(0)
        sumCursor.close()

        val pbTotal = findViewById<ProgressBar>(R.id.pbTotalBudget)
        val tvStats = findViewById<TextView>(R.id.tvTotalBudgetStats)
        val progress = if(totalGoal > 0) ((totalSpent / totalGoal) * 100).toInt() else 0
        pbTotal.progress = progress
        if(progress > 100) pbTotal.progressDrawable.setTint(Color.RED)
        else pbTotal.progressDrawable.setTint(Color.BLUE)
        tvStats.text = getString(R.string.fmt_budget_stats, totalSpent, totalGoal)

        val leftover = income - totalSpent
        tvLeftover.text = getString(R.string.fmt_leftover, income, leftover)
        if(leftover < 0) tvLeftover.setTextColor(Color.RED)
        else tvLeftover.setTextColor(Color.parseColor("#4CAF50"))

        layoutCategoryProgress.removeAllViews()
        val pieData = mutableMapOf<String, Double>()

        val catCursor = db.rawQuery("""
            SELECT c.name, c.max_limit, SUM(e.amount) 
            FROM categories c 
            LEFT JOIN expenses e ON c.id = e.category_id AND e.date >= ?
            GROUP BY c.id
        """, arrayOf(startMonth.toString()))

        while(catCursor.moveToNext()) {
            val cName = catCursor.getString(0)
            val cLimit = catCursor.getDouble(1)
            val cSpent = if(catCursor.isNull(2)) 0.0 else catCursor.getDouble(2)

            if(cSpent > 0) pieData[cName] = cSpent

            val itemLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 10, 0, 10)
            }
            val titleView = TextView(this).apply {
                text = getString(R.string.fmt_cat_progress, cName, cSpent, cLimit)
            }
            if (cSpent > cLimit) titleView.setTextColor(Color.RED)

            val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                this.progress = if(cLimit > 0) ((cSpent / cLimit) * 100).toInt() else 0
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 20)
            }
            itemLayout.addView(titleView)
            itemLayout.addView(pb)
            layoutCategoryProgress.addView(itemLayout)
        }
        catCursor.close()

        pieChartContainer.removeAllViews()
        if(pieData.isNotEmpty()) {
            val pieView = SimplePieView(this)
            pieView.setData(pieData)
            pieChartContainer.addView(pieView)
        } else {
            val tv = TextView(this).apply {
                setText(R.string.text_no_graph_data)
                gravity = android.view.Gravity.CENTER
            }
            pieChartContainer.addView(tv)
        }

        val badgeText = findViewById<TextView>(R.id.tvBadgeText)
        val badgeIcon = findViewById<TextView>(R.id.tvBadgeIcon)
        if (totalSpent <= totalGoal && totalSpent > 0) {
            badgeIcon.setText(R.string.badge_trophy)
            badgeText.setText(R.string.status_gold)
        } else if (totalSpent == 0.0) {
            badgeIcon.setText(R.string.badge_sleep)
            badgeText.setText(R.string.status_no_data)
        } else {
            badgeIcon.setText(R.string.badge_warn)
            badgeText.setText(R.string.status_over)
        }

        drawGraph(db, startMonth)
    }

    private fun drawGraph(db: SQLiteDatabase, startDate: Long) {
        graphContainer.removeAllViews()

        val dailyTotals = mutableMapOf<Int, Double>()
        val cursor = db.rawQuery("""
            SELECT date, amount FROM expenses WHERE date >= ? ORDER BY date ASC
        """, arrayOf(startDate.toString()))

        var maxSpent = 1.0

        while(cursor.moveToNext()) {
            val dateMillis = cursor.getLong(0)
            val amount = cursor.getDouble(1)

            val cal = Calendar.getInstance()
            cal.timeInMillis = dateMillis
            val day = cal.get(Calendar.DAY_OF_MONTH)

            val current = dailyTotals.getOrDefault(day, 0.0)
            dailyTotals[day] = current + amount
            if ((current + amount) > maxSpent) maxSpent = current + amount
        }
        cursor.close()

        for ((day, amount) in dailyTotals) {
            val barLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.BOTTOM
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                setPadding(4,0,4,0)
            }

            val barHeightRatio = (amount / maxSpent).toFloat()
            val viewBar = View(this).apply {
                setBackgroundColor(Color.parseColor("#6200EE"))
                layoutParams = LinearLayout.LayoutParams(50, (400 * barHeightRatio).toInt().coerceAtLeast(10))
            }

            val tvLabel = TextView(this).apply {
                text = day.toString()
                gravity = android.view.Gravity.CENTER
                textSize = 10f
            }

            barLayout.addView(viewBar)
            barLayout.addView(tvLabel)
            graphContainer.addView(barLayout)
        }

        if(dailyTotals.isEmpty()) {
            val tv = TextView(this).apply { setText(R.string.text_no_graph_data) }
            graphContainer.addView(tv)
        }
    }

    class ExpenseAdapter(private val expenses: List<Expense>, private val onClick: (String?) -> Unit) : RecyclerView.Adapter<ExpenseAdapter.VH>() {
        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvDesc: TextView = v.findViewById(android.R.id.text1)
            val tvInfo: TextView = v.findViewById(android.R.id.text2)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(android.R.layout.simple_list_item_2, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = expenses[position]
            val sdf = SimpleDateFormat("dd/MM", Locale.getDefault())
            val ctx = holder.itemView.context
            holder.tvDesc.text = ctx.getString(R.string.fmt_list_item_title, e.desc, e.amount)
            val clipIcon = if(e.imgUri != null) "📎" else ""
            holder.tvInfo.text = ctx.getString(R.string.fmt_list_item_desc, sdf.format(Date(e.date)), e.catName, clipIcon)
            holder.itemView.setOnClickListener { onClick(e.imgUri) }
        }

        override fun getItemCount() = expenses.size
    }
}