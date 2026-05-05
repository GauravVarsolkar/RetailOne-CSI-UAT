package com.retailone.pos.ui.Activity.DashboardActivity

import NumberFormatter
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.gson.Gson
import com.retailone.pos.R
import com.retailone.pos.adapter.ReturnReasonAdapter
import com.retailone.pos.adapter.ReturnSalesItemAdapter
import com.retailone.pos.databinding.ActivitySearchReturnProductBinding
import com.retailone.pos.interfaces.OnReturnQuantityChangeListener
import com.retailone.pos.localstorage.DataStore.LoginSession
import com.retailone.pos.localstorage.SharedPreference.LocalReturnCartHelper
import com.retailone.pos.localstorage.SharedPreference.LocalizationHelper
import com.retailone.pos.localstorage.SharedPreference.OrganisationDetailsHelper
import com.retailone.pos.models.LocalizationModel.LocalizationData
import com.retailone.pos.models.ReturnSalesItemModel.BatchReturnItem
import com.retailone.pos.models.ReturnSalesItemModel.ReturnItemData
import com.retailone.pos.models.ReturnSalesItemModel.ReturnItemReq
import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleReqModel.ReturnSaleReq
import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleReqModel.ReturnedItem
import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleResModel.ReturnSaleRes
import com.retailone.pos.models.ReturnSalesItemModel.SalesItem
import com.retailone.pos.models.ReturnSalesItemModel.SalesReturnReasonModel.ReturnReasonData
import com.retailone.pos.ui.Activity.MPOSDashboardActivity
import com.retailone.pos.utils.PrinterUtil
import com.retailone.pos.viewmodels.DashboardViewodel.ReturnSalesDetailsViewmodel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class SearchReturnProductActivity : AppCompatActivity(), OnReturnQuantityChangeListener {

    lateinit var binding: ActivitySearchReturnProductBinding
    lateinit var returnsale_viewmodel: ReturnSalesDetailsViewmodel
    lateinit var returnSalesItemAdapter: ReturnSalesItemAdapter
    var returnItemList = mutableListOf<SalesItem>()
    var returnReasonList: MutableList<ReturnReasonData> = mutableListOf()
    lateinit var returnItemData: ReturnItemData
    var reasonid = -1
    var storeid = 0
    var store_manager_id = "0"
    lateinit var localizationData: LocalizationData
    private var printerUtil: PrinterUtil? = null
    private var returnbatchItemList = mutableListOf<BatchReturnItem>()

    // ✅ ADD THIS: Store current batch list for calculation
    private var currentBatchList = mutableListOf<BatchReturnItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchReturnProductBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.relativeLayout.isVisible = false
        binding.relativeLayout2.isVisible = false

        val invoiceIdFromIntent = intent.getStringExtra("invoice_id")
        returnsale_viewmodel = ViewModelProvider(this)[ReturnSalesDetailsViewmodel::class.java]
        localizationData = LocalizationHelper(this).getLocalizationData()
        val loginSession = LoginSession.getInstance(this)

        lifecycleScope.launch {
            storeid = loginSession.getStoreID().first().toInt()
            store_manager_id = loginSession.getStoreManagerID().first().toString()
            if (!invoiceIdFromIntent.isNullOrEmpty()) {
                binding.searchBar.setQuery(invoiceIdFromIntent, false)
                returnsale_viewmodel.callReturnSalesDetailsApi(
                    ReturnItemReq(invoice_id = invoiceIdFromIntent),
                    this@SearchReturnProductActivity
                )
            }
        }

        binding.addcart.setOnClickListener {
            returnbatchItemList.clear()
            currentBatchList.clear()  // ✅ Clear batch list too
            if (binding.searchBar.query.toString().trim() == "") {
                showMessage("Enter a valid Invoice ID")
            } else {
                returnsale_viewmodel.callReturnSalesDetailsApi(
                    ReturnItemReq(
                        invoice_id = binding.searchBar.query.toString().trim()
                    ), this@SearchReturnProductActivity
                )
            }
        }

        binding.addproductLayout.setOnClickListener {
            showMessage("Enter Invoice ID and Search")
        }

        returnsale_viewmodel.loadingLiveData.observe(this) {
            binding.progress.isVisible = it.isProgress
            if (it.isMessage) showMessage(it.message)
        }

        printerUtil = PrinterUtil(this)
        enableBackButton()
        preparePositemRCV()
        returnsale_viewmodel.callSaleReturnReasonApi(this)

        //dev
        returnsale_viewmodel.returnitem_liveData.observe(this) {
            Log.d("BACKEND_RAW_RESPONSE", "========== Return Sales Details API Response ==========")
//
            Log.d("BACKEND_RAW_RESPONSE", "Status: ${it.status}")
            Log.d("BACKEND_RAW_RESPONSE", "Message: ${it.message}")
            Log.d("BACKEND_RAW_RESPONSE", "Data size: ${it.data.size}")
            Log.d("BACKEND_RAW_RESPONSE", "======================================================")

            if (it.data.isNotEmpty()) {
                val data = it.data[0]

                if (data.total_refunded_amount > 0) {
                    // ✅ ALREADY RETURNED - Show NEW summary card only
                    showMessage("This invoice has already been returned and cannot be returned again.")
                    returnItemData = data
                    returnItemList = data.salesItems.toMutableList()
                    returnSalesItemAdapter = ReturnSalesItemAdapter(
                        it.data,
                        this@SearchReturnProductActivity,
                        this
                    ) { batchList ->
                        Log.d("rtn", batchList.toString())
                        returnbatchItemList = batchList.toMutableList()
                        currentBatchList = batchList.toMutableList()
                    }

                    binding.positemRcv.adapter = returnSalesItemAdapter
                    binding.positemRcv.isVisible = true
                    binding.addproductLayout.isVisible = false
                    binding.reasonLayout.isVisible = false

                    // ✅ Show ONLY the new summary card
                    binding.summaryCard.isVisible = true
                    updateSummaryCard(
                        subtotal = data.sub_total.toDouble(),
                        tax = data.tax_amount.toDouble(),
                        total = data.grand_total.toDouble()
                    )

                    // ❌ Hide old payment card and bottom layouts
                    binding.paymentcard.isVisible = false
                    binding.relativeLayout.isVisible = false
                    binding.relativeLayout2.isVisible = false

                } else {
                    // ✅ NORMAL RETURN FLOW - Keep old UI (NO summary card)
                    returnItemData = data
                    returnItemList = data.salesItems.toMutableList()

                    returnSalesItemAdapter = ReturnSalesItemAdapter(
                        it.data,
                        this@SearchReturnProductActivity,
                        this
                    ) { batchList ->  // ✅ This receives batch-level data
                        Log.d("rtn", batchList.toString())
                        returnbatchItemList = batchList.toMutableList()
                        currentBatchList = batchList.toMutableList()  // ✅ Store it

                        // ✅ RECALCULATE TOTALS when batches change
                        recalculateTotalsFromBatches()
                    }

                    binding.positemRcv.adapter = returnSalesItemAdapter
                    binding.positemRcv.isVisible = true
                    binding.addproductLayout.isVisible = false
                    binding.reasonLayout.isVisible = true

                    // ❌ HIDE new summary card for normal returns
                    binding.summaryCard.isVisible = false

                    // ✅ Show OLD payment card and bottom layouts
                    binding.relativeLayout.isVisible = true
                    binding.relativeLayout2.isVisible = true
                    binding.paymentcard.isVisible = false

                    // ✅ Set initial invoice totals
                    val subtotalValue = data.sub_total.toDouble()
                    val taxValue = data.tax_amount.toDouble()
                    val grandValue = data.grand_total.toDouble()

                    val roundedSubtotal = BigDecimal.valueOf(subtotalValue)
                        .setScale(0, RoundingMode.HALF_UP)
                    val roundedTax = BigDecimal.valueOf(taxValue)
                        .setScale(0, RoundingMode.HALF_UP)

                    binding.subtotal.setText(roundedSubtotal.toPlainString())

                    val taxDisplay = formatTaxForDisplay(data.tax)
                    binding.taxfield.setText("(+) Tax @$taxDisplay")

                    binding.taxAmount.setText(roundedTax.toPlainString())
                    binding.alltotalAmount.setText(
                        NumberFormatter().formatPrice(grandValue.toString(), localizationData)
                    )
                }

                // ✅ Logging
                Log.d("VISIBILITY_DEBUG", "summaryCard.isVisible = ${binding.summaryCard.isVisible}")
                Log.d("VISIBILITY_DEBUG", "paymentcard.isVisible = ${binding.paymentcard.isVisible}")
                Log.d("VISIBILITY_DEBUG", "relativeLayout.isVisible = ${binding.relativeLayout.isVisible}")
                Log.d("VISIBILITY_DEBUG", "relativeLayout2.isVisible = ${binding.relativeLayout2.isVisible}")

            } else {
                showMessage("No Invoice Found")

                binding.positemRcv.isVisible = false
                binding.addproductLayout.isVisible = true
                binding.reasonLayout.isVisible = false
                binding.summaryCard.isVisible = false
                binding.paymentcard.isVisible = false
                binding.relativeLayout.isVisible = false
                binding.relativeLayout2.isVisible = false
            }
        }

        returnsale_viewmodel.returnsalesubmit_liveData.observe(this) {
            if (it.status == 1) {
                showSucessDialog(it.message, it)
            } else {
                showMessage(it.message)
            }
        }

        returnsale_viewmodel.loadingLiveData.observe(this) {
            binding.progress.isVisible = it.isProgress
            if (it.isMessage) showMessage(it.message)
        }

        setToolbarImage()

        returnsale_viewmodel.salesreturnreason_liveData.observe(this) {
            returnReasonList = it.data.toMutableList()
            binding.reasonInput.setAdapter(ReturnReasonAdapter(this, 0, returnReasonList))
        }

        binding.reasonInput.setOnClickListener {
            if (returnReasonList.isEmpty()) {
                showMessage("Return reason not found, try after sometime")
            }
        }

        binding.reasonInput.setOnItemClickListener { parent, view, position, id ->
            binding.reasonInput.setText(returnReasonList[position].reason_name, false)
            reasonid = returnReasonList[position].id
        }

        binding.nextlayout.setOnClickListener {
            if (returnbatchItemList.isNotEmpty()) {
                callReturnAPI(returnbatchItemList)
            } else {
                showMessage("You haven't Return anything")
            }
        }
    }

    /**
     * Updates the summary card with subtotal, tax, and total
     */
    private fun updateSummaryCard(subtotal: Double, tax: Double, total: Double, discount: Double = 0.0) {
        val roundedSubtotal = BigDecimal.valueOf(subtotal).setScale(0, RoundingMode.HALF_UP)
        val roundedTax = BigDecimal.valueOf(tax).setScale(0, RoundingMode.HALF_UP)
        val roundedTotal = BigDecimal.valueOf(total).setScale(0, RoundingMode.HALF_UP)

        binding.tvSubtotalValue.text = NumberFormatter().formatPrice(
            roundedSubtotal.toPlainString(),
            localizationData
        )

        binding.tvTaxValue.text = NumberFormatter().formatPrice(
            roundedTax.toPlainString(),
            localizationData
        )

        binding.tvTotalValue.text = NumberFormatter().formatPrice(
            roundedTotal.toPlainString(),
            localizationData
        )

        if (discount > 0.0) {
            binding.discountSummaryRow.isVisible = true
            binding.tvDiscountValue.text = NumberFormatter().formatPrice(
                String.format(Locale.US, "%.2f", discount),
                localizationData
            )
        } else {
            binding.discountSummaryRow.isVisible = false
        }
    }

    private fun formatTaxForDisplay(raw: Any?): String {
        val s0 = raw?.toString()?.trim().orEmpty()
        if (s0.isEmpty()) return "0"

        val s1 = s0.replace(Regex("[^0-9.,]"), "").replace(',', '.')
        if (s1.isEmpty() || s1 == ".") return "0"

        if (s1.contains('.')) {
            return try {
                val value = BigDecimal(s1)
                val rounded = value.setScale(0, RoundingMode.HALF_UP)
                rounded.toPlainString()
            } catch (_: Exception) {
                s1
            }
        }

        val n = s1.toLongOrNull() ?: return s1
        val scaled = n / 10.0
        return BigDecimal.valueOf(scaled).setScale(0, RoundingMode.HALF_UP).toPlainString()
    }

    private fun purchasedQtyFor(salesItemId: Int): Int {
        val q = returnItemData.sales_items.orEmpty().firstOrNull { it.id == salesItemId }?.quantity
            ?: 0.0
        return kotlin.math.ceil(q).toInt()
    }

    private fun buildReplaceLines(): List<ReturnedItem> {
        val defectMap: Map<Int, Pair<Int, Int>> = returnbatchItemList
            .groupBy { it.sales_item_id }
            .mapValues { (_, batches) ->
                val totalBoxes = batches.sumOf { it.defective_boxes ?: 0 }
                val totalPacks = batches.sumOf { it.defective_bottles ?: 0 }
                totalBoxes to totalPacks
            }

        val output = mutableListOf<ReturnedItem>()

        val cartLines = LocalReturnCartHelper.getCartItems(this)
        if (cartLines.isNotEmpty()) {
            cartLines.forEach { line ->
                val (boxes, packs) = defectMap[line.id] ?: (0 to 0)
                output.add(
                    ReturnedItem(
                        id = line.id,
                        return_quantity = line.return_quantity,
                        defective_boxes = boxes,
                        defective_bottles = packs
                    )
                )
            }
            return output
        }

        if (defectMap.isNotEmpty()) {
            val qtyMap = returnbatchItemList
                .groupBy { it.sales_item_id }
                .mapValues { (_, batches) ->
                    batches.sumOf { it.return_quantity ?: 0 }
                }

            defectMap.forEach { (salesItemId, boxesPacks) ->
                val (boxes, packs) = boxesPacks
                val userQty = qtyMap[salesItemId] ?: 0

                output.add(
                    ReturnedItem(
                        id = salesItemId,
                        return_quantity = userQty,
                        defective_boxes = boxes,
                        defective_bottles = packs
                    )
                )
            }

            return output.filter {
                (it.defective_boxes ?: 0) > 0 ||
                        (it.defective_bottles ?: 0) > 0 ||
                        (it.return_quantity ?: 0) > 0
            }
        }

        val detailed = returnItemData.sales_items.orEmpty()
        detailed.forEach { si ->
            output.add(
                ReturnedItem(
                    id = si.id,
                    return_quantity = kotlin.math.ceil(si.quantity).toInt(),
                    defective_boxes = 0,
                    defective_bottles = 0
                )
            )
        }

        return output
    }

    private fun callReturnAPI(returnbatchItemList: MutableList<BatchReturnItem>) {
        val savedItems = buildReplaceLines()
        if (savedItems.isEmpty()) {
            showMessage("No items saved for return.")
            return
        }
        if (reasonid != -1) {
            val return_data = ReturnSaleReq(
                store_id = storeid,
                store_manager_id = store_manager_id.toInt(),
                reason_id = reasonid,
                sales_id = returnItemData.id,
                returned_items = savedItems
            )
            returnsale_viewmodel.callReturnSalesSubmitApi(
                return_data, this@SearchReturnProductActivity
            )
            LocalReturnCartHelper.clearCart(this)
        } else {
            showMessage("please select any reason for return")
        }
    }

    private fun setToolbarImage() {
        val organisation_data = OrganisationDetailsHelper(this).getOrganisationData()
        Glide.with(this).load(organisation_data.image_url + organisation_data.fabicon)
            .fitCenter()
            .placeholder(R.drawable.mlogo)
            .error(R.drawable.mlogo)
            .into(binding.image)
    }

    private fun preparePositemRCV() {
        binding.positemRcv.apply {
            layoutManager = LinearLayoutManager(
                this@SearchReturnProductActivity, RecyclerView.VERTICAL, false
            )
        }
    }

    private fun enableBackButton() {
        setSupportActionBar(binding.toolbar)
        val actionbar = supportActionBar
        actionbar!!.title = "New Activity"
        actionbar.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.svg_back_arrow_white)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun showMessage(msg: String) {
        Toast.makeText(this@SearchReturnProductActivity, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onReturnQuantityChange(position: Int, newQuantity: Int) {
        Log.d("QUANTITY_CHANGE_DEBUG", "========== onReturnQuantityChange ==========")
        Log.d("QUANTITY_CHANGE_DEBUG", "position: $position")
        Log.d("QUANTITY_CHANGE_DEBUG", "newQuantity: $newQuantity")
        returnItemList[position].return_quantity = newQuantity
        returnItemList[position].refund_amount = newQuantity * returnItemList[position].retail_price

        Log.d("QUANTITY_CHANGE_DEBUG", "Calling recalculateTotals()")
        recalculateTotals()
    }


    // ✅ NEW FUNCTION - Calculate totals from BATCH-level data with INDIVIDUAL tax rates
// ✅ NEW FUNCTION - Calculate totals using tax percentage from backend
    private fun recalculateTotalsFromBatches() {
        Log.e("TAX_FIX_DEBUG", "🔥🔥🔥 recalculateTotalsFromBatches() CALLED 🔥🔥🔥")

        if (!this::returnItemData.isInitialized) {
            Log.e("TAX_FIX_DEBUG", "❌ returnItemData NOT initialized yet - exiting")
            return
        }

        binding.relativeLayout.isVisible = true
        binding.relativeLayout2.isVisible = true

        Log.d("TAX_FIX_DEBUG", "========== recalculateTotalsFromBatches() START ==========")
        Log.d("TAX_FIX_DEBUG", "currentBatchList.size: ${currentBatchList.size}")

        // Check if any batches have been selected
        if (currentBatchList.isEmpty() || currentBatchList.all { it.batch_return_quantity == 0 }) {
            Log.d("TAX_FIX_DEBUG", "No batches selected - showing original invoice totals")

            val subtotalValue = returnItemData.sub_total.toDouble()
            val taxValue = returnItemData.tax_amount.toDouble()
            val grandValue = returnItemData.grand_total.toDouble()

            val roundedSubtotal = BigDecimal.valueOf(subtotalValue).setScale(0, RoundingMode.HALF_UP)
            val roundedTax = BigDecimal.valueOf(taxValue).setScale(0, RoundingMode.HALF_UP)
            val roundedGrandTotal = BigDecimal.valueOf(grandValue).setScale(0, RoundingMode.HALF_UP)

            binding.subtotal.setText(roundedSubtotal.toPlainString())

            val taxDisplay = formatTaxForDisplay(returnItemData.tax)
            binding.taxfield.setText("(+) Tax @$taxDisplay")

            binding.taxAmount.setText(roundedTax.toPlainString())
            binding.alltotalAmount.setText(roundedGrandTotal.toPlainString())

            Log.d("TAX_FIX_DEBUG", "========== recalculateTotalsFromBatches() END ==========")
            return
        }

        // ✅ Get detailed items from sales_items
        val detailedItems = returnItemData.sales_items.orEmpty()

        Log.d("TAX_FIX_DEBUG", "detailedItems.size: ${detailedItems.size}")

        // ✅ Calculate from batch-level data using backend tax percentage per item
        var subtotal = 0.0
        var taxAmount = 0.0
        val taxRatesUsed = mutableSetOf<Double>()

        currentBatchList.forEachIndexed { index, batch ->
            val qty = batch.batch_return_quantity

            if (qty > 0) {
                Log.d("TAX_FIX_DEBUG", "--- Batch $index ---")
                Log.d("TAX_FIX_DEBUG", "  batch: ${batch.batch}")
                Log.d("TAX_FIX_DEBUG", "  sales_item_id: ${batch.sales_item_id}")
                Log.d("TAX_FIX_DEBUG", "  batch_return_quantity: $qty")
                Log.d("TAX_FIX_DEBUG", "  retail_price: ${batch.retail_price}")

                // ✅ Find matching item from sales_items to get individual tax percentage
                val detailedItem = detailedItems.firstOrNull { item ->
                    item.id == batch.sales_item_id &&
                            (batch.batch == null || item.batch?.trim()?.equals(batch.batch?.trim(), ignoreCase = true) == true)
                }

                if (detailedItem != null) {
                    val retailPrice = detailedItem.retail_price
                    val taxExclusivePrice = detailedItem.tax_exclusive_price ?: retailPrice

                    // ✅ Calculate tax percentage for THIS item from backend data
                    val itemTaxPercent = if (taxExclusivePrice > 0 && taxExclusivePrice != retailPrice) {
                        ((retailPrice - taxExclusivePrice) / taxExclusivePrice) * 100
                    } else {
                        0.0
                    }

                    taxRatesUsed.add(itemTaxPercent)

                    // ✅ Calculate subtotal using tax-exclusive price * quantity
                    val itemSubtotal = taxExclusivePrice * qty
                    subtotal += itemSubtotal

                    // ✅ Calculate tax amount: subtotal * (tax% / 100)
                    val itemTax = itemSubtotal * (itemTaxPercent / 100.0)
                    taxAmount += itemTax

                    Log.d("TAX_FIX_DEBUG", "  ✅ Found detailed item:")
                    Log.d("TAX_FIX_DEBUG", "    product_id: ${detailedItem.product_id}")
                    Log.d("TAX_FIX_DEBUG", "    retail_price: $retailPrice")
                    Log.d("TAX_FIX_DEBUG", "    tax_exclusive_price: $taxExclusivePrice")
                    Log.d("TAX_FIX_DEBUG", "    itemTaxPercent: $itemTaxPercent% (from backend)")
                    Log.d("TAX_FIX_DEBUG", "    quantity: $qty")
                    Log.d("TAX_FIX_DEBUG", "    itemSubtotal: $itemSubtotal")
                    Log.d("TAX_FIX_DEBUG", "    itemTax (subtotal * tax%): $itemTax")
                } else {
                    // ✅ Fallback: if no detailed item found, use batch retail_price
                    Log.w("TAX_FIX_DEBUG", "  ⚠️ No detailed item found for sales_item_id: ${batch.sales_item_id}")

                    val retailPrice = batch.retail_price ?: 0.0

                    // Use invoice-level tax as fallback
                    val taxPercentage = returnItemData.tax.toDoubleOrNull() ?: 0.0
                    taxRatesUsed.add(taxPercentage)

                    val divisor = 1 + (taxPercentage / 100.0)
                    val taxExclusivePrice = retailPrice / divisor

                    val itemSubtotal = taxExclusivePrice * qty
                    subtotal += itemSubtotal

                    val itemTax = itemSubtotal * (taxPercentage / 100.0)
                    taxAmount += itemTax

                    Log.d("TAX_FIX_DEBUG", "    Using fallback tax: $taxPercentage%")
                    Log.d("TAX_FIX_DEBUG", "    itemSubtotal: $itemSubtotal")
                    Log.d("TAX_FIX_DEBUG", "    itemTax: $itemTax")
                }
            }
        }

        Log.d("TAX_FIX_DEBUG", "FINAL subtotal: $subtotal")
        Log.d("TAX_FIX_DEBUG", "FINAL taxAmount: $taxAmount")

        val roundedSubtotal = BigDecimal.valueOf(subtotal).setScale(0, RoundingMode.HALF_UP)
        val roundedTax = BigDecimal.valueOf(taxAmount).setScale(0, RoundingMode.HALF_UP)
        val grandTotal = roundedSubtotal.add(roundedTax)

        Log.d("TAX_FIX_DEBUG", "ROUNDED subtotal: $roundedSubtotal")
        Log.d("TAX_FIX_DEBUG", "ROUNDED tax: $roundedTax")
        Log.d("TAX_FIX_DEBUG", "GRAND TOTAL: $grandTotal")

        // ✅ Update tax label based on actual calculated tax rates
        val taxDisplay = if (taxRatesUsed.size > 1) {
            "Multiple (${taxRatesUsed.sorted().joinToString(", ") { "%.0f%%".format(it) }})"
        } else {
            val singleRate = taxRatesUsed.firstOrNull() ?: 0.0
            "%.0f%%".format(singleRate)
        }

        binding.subtotal.setText(roundedSubtotal.toPlainString())
        binding.taxfield.setText("(+) Tax @$taxDisplay")
        binding.taxAmount.setText(roundedTax.toPlainString())
        binding.alltotalAmount.setText(grandTotal.toPlainString())

        Log.d("TAX_FIX_DEBUG", "Tax display: $taxDisplay")
        Log.d("TAX_FIX_DEBUG", "========== recalculateTotalsFromBatches() END ==========")
    }

    // ✅ Redirect old function to new one
    private fun recalculateTotals() {
        recalculateTotalsFromBatches()
    }

    private fun showSucessDialog(msg: String, returnSaleRes: ReturnSaleRes) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.pos_sucess_dialog)
        dialog.setCancelable(false)
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setCanceledOnTouchOutside(false)

        val confirm = dialog.findViewById<MaterialButton>(R.id.prefer_confirm)
        val logoutMsg = dialog.findViewById<TextView>(R.id.logout_msg)
        val print_receipt = dialog.findViewById<MaterialButton>(R.id.print_receipt)

        logoutMsg.text = msg
        logoutMsg.textSize = 16F

        confirm.setOnClickListener {
            dialog.dismiss()
            val intent = Intent(this@SearchReturnProductActivity, MPOSDashboardActivity::class.java)
            startActivity(intent)
            finish()
        }

        print_receipt.setOnClickListener {
            printerUtil?.printReturnReceiptData(returnSaleRes)
        }
        dialog.show()
    }

    fun dismissKeyboard(view: View) {
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    override fun onBackPressed() {
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        printerUtil?.registerBatteryReceiver()
    }

    override fun onPause() {
        super.onPause()
        printerUtil?.unregisterBatteryReceiver()
    }
}

//package com.retailone.pos.ui.Activity.DashboardActivity
//
//import NumberFormatter
//import android.app.Dialog
//import android.content.Context
//import android.content.Intent
//import android.os.Bundle
//import android.os.Handler
//import android.os.Looper
//import android.util.Log
//import android.view.View
//import android.view.ViewGroup
//import android.view.inputmethod.InputMethodManager
//import android.widget.ImageView
//import android.widget.TextView
//import android.widget.Toast
//import androidx.appcompat.app.AppCompatActivity
//import androidx.core.view.isVisible
//import androidx.lifecycle.ViewModelProvider
//import androidx.lifecycle.lifecycleScope
//import androidx.recyclerview.widget.LinearLayoutManager
//import androidx.recyclerview.widget.RecyclerView
//import com.bumptech.glide.Glide
//import com.google.android.material.button.MaterialButton
//import com.google.gson.Gson
//import com.retailone.pos.R
//import com.retailone.pos.adapter.ReturnReasonAdapter
//import com.retailone.pos.adapter.ReturnSalesItemAdapter
//import com.retailone.pos.adapter.ReturnSalesItemBatchAdapter
//import com.retailone.pos.adapter.SalesListAdapter
//import com.retailone.pos.databinding.ActivityReturnSaleBinding
//import com.retailone.pos.databinding.ActivitySearchReturnProductBinding
//import com.retailone.pos.interfaces.OnReturnQuantityChangeListener
//import com.retailone.pos.localstorage.DataStore.LoginSession
//import com.retailone.pos.localstorage.SharedPreference.LocalReturnCartHelper
//import com.retailone.pos.localstorage.SharedPreference.LocalizationHelper
//import com.retailone.pos.localstorage.SharedPreference.OrganisationDetailsHelper
//import com.retailone.pos.models.LocalizationModel.LocalizationData
//import com.retailone.pos.models.ReplaceModel.ReplaceReturnedItem
//import com.retailone.pos.models.ReturnSalesItemModel.BatchReturnItem
//import com.retailone.pos.models.ReturnSalesItemModel.ReturnItemData
//import com.retailone.pos.models.ReturnSalesItemModel.ReturnItemReq
//import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleReqModel.ReturnSaleReq
//import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleReqModel.ReturnedItem
//import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleResModel.ReturnSaleRes
//import com.retailone.pos.models.ReturnSalesItemModel.SalesItem
//import com.retailone.pos.models.ReturnSalesItemModel.SalesReturnReasonModel.ReturnReasonData
//import com.retailone.pos.ui.Activity.MPOSDashboardActivity
//import com.retailone.pos.utils.PrinterUtil
//import com.retailone.pos.viewmodels.DashboardViewodel.ReturnSalesDetailsViewmodel
//import kotlinx.coroutines.flow.first
//import kotlinx.coroutines.launch
//import java.math.BigDecimal
//import java.text.DecimalFormat
//import java.text.SimpleDateFormat
//import java.util.Calendar
//import java.util.Locale
//import java.util.TimeZone
//import java.math.RoundingMode
//
//import kotlin.math.log
//
//class SearchReturnProductActivity : AppCompatActivity(), OnReturnQuantityChangeListener {
//
//    lateinit var binding: ActivitySearchReturnProductBinding
//    lateinit var returnsale_viewmodel: ReturnSalesDetailsViewmodel
//    lateinit var returnSalesItemAdapter: ReturnSalesItemAdapter
//    lateinit var salesListAdapter: SalesListAdapter
//    var returnItemList = mutableListOf<SalesItem>()
//    var returnReasonList: MutableList<ReturnReasonData> = mutableListOf()
//    lateinit var returnItemData: ReturnItemData
//    var reasonid = -1
//    var storeid = 0
//    var store_manager_id = "0"
//    lateinit var localizationData: LocalizationData
//    private var printerUtil: PrinterUtil? = null
//    private var returnbatchItemList = mutableListOf<BatchReturnItem>()
//
//    override fun onCreate(savedInstanceState: Bundle?) {
//        super.onCreate(savedInstanceState)
//        binding = ActivitySearchReturnProductBinding.inflate(layoutInflater)
//        setContentView(binding.root)
//        binding.relativeLayout.isVisible = false
//        binding.relativeLayout2.isVisible = false
//        val invoiceIdFromIntent = intent.getStringExtra("invoice_id")
//        returnsale_viewmodel = ViewModelProvider(this)[ReturnSalesDetailsViewmodel::class.java]
//        localizationData = LocalizationHelper(this).getLocalizationData()
//        val loginSession = LoginSession.getInstance(this)
//        lifecycleScope.launch {
//            storeid = loginSession.getStoreID().first().toInt()
//            store_manager_id = loginSession.getStoreManagerID().first().toString()
//            if (!invoiceIdFromIntent.isNullOrEmpty()) {
//                binding.searchBar.setQuery(invoiceIdFromIntent, false)
//                returnsale_viewmodel.callReturnSalesDetailsApi(
//                    ReturnItemReq(invoice_id = invoiceIdFromIntent),
//                    this@SearchReturnProductActivity
//                )
//            }
//        }
//
//        binding.addcart.setOnClickListener {
//            returnbatchItemList.clear()
//            if (binding.searchBar.query.toString().trim() == "") {
//                showMessage("Enter a valid Invoice ID")
//            } else {
//                //url
//                returnsale_viewmodel.callReturnSalesDetailsApi(
//                    ReturnItemReq(
//                        invoice_id = binding.searchBar.query.toString().trim()
//                    ), this@SearchReturnProductActivity
//                )
//
//            }
//        }
//
//        binding.addproductLayout.setOnClickListener {
//            showMessage("Enter Invoice ID and Search")
//        }
//
//        returnsale_viewmodel.loadingLiveData.observe(this) {
//            binding.progress.isVisible = it.isProgress
//            if (it.isMessage) showMessage(it.message)
//        }
//        printerUtil = PrinterUtil(this)
//        enableBackButton()
//        //dev
//        preparePositemRCV()
//        //after new deve
//        returnsale_viewmodel.callSaleReturnReasonApi(this)
//
//        //dev
//        returnsale_viewmodel.returnitem_liveData.observe(this) {
//            // ✅ Add this log to see raw response
//            Log.d("BACKEND_RAW_RESPONSE", "========== Return Sales Details API Response ==========")
//            Log.d("BACKEND_RAW_RESPONSE", "Raw JSON: ${Gson().toJson(it)}")
//            Log.d("BACKEND_RAW_RESPONSE", "Status: ${it.status}")
//            Log.d("BACKEND_RAW_RESPONSE", "Message: ${it.message}")
//            Log.d("BACKEND_RAW_RESPONSE", "Data size: ${it.data.size}")
//            Log.d("BACKEND_RAW_RESPONSE", "======================================================")
//
//            if (it.data.isNotEmpty()) {
//                val data = it.data[0]
//
//                if (data.total_refunded_amount > 0) {
//                    // ✅ ALREADY RETURNED - Show NEW summary card only
//                    showMessage("This invoice has already been returned and cannot be returned again.")
//                    returnItemData = data
//                    returnItemList = data.salesItems.toMutableList()
//                    returnSalesItemAdapter = ReturnSalesItemAdapter(
//                        it.data,
//                        this@SearchReturnProductActivity,
//                        this
//                    ) {
//                        Log.d("rtn", it.toString())
//                        returnbatchItemList = it.toMutableList()
//                    }
//
//                    binding.positemRcv.adapter = returnSalesItemAdapter
//                    binding.positemRcv.isVisible = true
//                    binding.addproductLayout.isVisible = false
//                    binding.reasonLayout.isVisible = false
//
//                    // ✅ Show ONLY the new summary card
//                    binding.summaryCard.isVisible = true
//                    updateSummaryCard(
//                        subtotal = data.sub_total.toDouble(),
//                        tax = data.tax_amount.toDouble(),
//                        total = data.grand_total.toDouble()
//                    )
//
//                    // ❌ Hide old payment card and bottom layouts
//                    binding.paymentcard.isVisible = false
//                    binding.relativeLayout.isVisible = false
//                    binding.relativeLayout2.isVisible = false
//
//                } else {
//                    // ✅ NORMAL RETURN FLOW - Keep old UI (NO summary card)
//                    returnItemData = data
//                    returnItemList = data.salesItems.toMutableList()
//                    returnSalesItemAdapter = ReturnSalesItemAdapter(
//                        it.data,
//                        this@SearchReturnProductActivity,
//                        this
//                    ) {
//                        Log.d("rtn", it.toString())
//                        returnbatchItemList = it.toMutableList()
//                    }
//
//                    binding.positemRcv.adapter = returnSalesItemAdapter
//                    binding.positemRcv.isVisible = true
//                    binding.addproductLayout.isVisible = false
//                    binding.reasonLayout.isVisible = true
//
//                    // ❌ HIDE new summary card for normal returns
//                    binding.summaryCard.isVisible = false
//
//                    // ✅ Show OLD payment card and bottom layouts
//                    binding.relativeLayout.isVisible = true
//                    binding.relativeLayout2.isVisible = true
//                    binding.paymentcard.isVisible = false
//
//                    // ✅ Direct conversion from Int to Double
//                    val subtotalValue = data.sub_total.toDouble()
//                    val taxValue = data.tax_amount.toDouble()
//                    val grandValue = data.grand_total.toDouble()
//
//                    // Round subtotal to nearest whole number
//                    val roundedSubtotal = BigDecimal.valueOf(subtotalValue)
//                        .setScale(0, RoundingMode.HALF_UP)
//
//                    // Round tax to nearest whole number
//                    val roundedTax = BigDecimal.valueOf(taxValue)
//                        .setScale(0, RoundingMode.HALF_UP)
//
//                    binding.subtotal.setText(roundedSubtotal.toPlainString())
//
//                    val taxDisplay = formatTaxForDisplay(data.tax)
//                    binding.taxfield.setText("(+) Tax @$taxDisplay")
//
//                    binding.taxAmount.setText(roundedTax.toPlainString())
//                    binding.alltotalAmount.setText(
//                        NumberFormatter().formatPrice(grandValue.toString(), localizationData)
//                    )
//                }
//
//                // ✅ Logging
//                Log.d("VISIBILITY_DEBUG", "summaryCard.isVisible = ${binding.summaryCard.isVisible}")
//                Log.d("VISIBILITY_DEBUG", "paymentcard.isVisible = ${binding.paymentcard.isVisible}")
//                Log.d("VISIBILITY_DEBUG", "relativeLayout.isVisible = ${binding.relativeLayout.isVisible}")
//                Log.d("VISIBILITY_DEBUG", "relativeLayout2.isVisible = ${binding.relativeLayout2.isVisible}")
//
//            } else {
//                showMessage("No Invoice Found")
//
//                binding.positemRcv.isVisible = false
//                binding.addproductLayout.isVisible = true
//                binding.reasonLayout.isVisible = false
//                binding.summaryCard.isVisible = false
//                binding.paymentcard.isVisible = false
//                binding.relativeLayout.isVisible = false
//                binding.relativeLayout2.isVisible = false
//            }
//        }
//
//
//
//        returnsale_viewmodel.returnsalesubmit_liveData.observe(this) {
//
//            if (it.status == 1) {
//                //showMessage(it.message)
//                showSucessDialog(it.message, it)
//            } else {
//                showMessage(it.message)
//            }
//        }
//
//        returnsale_viewmodel.loadingLiveData.observe(this) {
//            binding.progress.isVisible = it.isProgress
//
//            if (it.isMessage) showMessage(it.message)
//        }
//
//        setToolbarImage()
//
//        returnsale_viewmodel.salesreturnreason_liveData.observe(this) {
//            returnReasonList = it.data.toMutableList()
//            binding.reasonInput.setAdapter(ReturnReasonAdapter(this, 0, returnReasonList))
//        }
//
//        binding.reasonInput.setOnClickListener {
//            if (returnReasonList.isEmpty()) {
//                showMessage("Return reason not found, try after sometime")
//            }
//        }
//
//        binding.reasonInput.setOnItemClickListener { parent, view, position, id ->
//            binding.reasonInput.setText(returnReasonList[position].reason_name, false)
//            reasonid = returnReasonList[position].id
//        }
//
//
//        binding.nextlayout.setOnClickListener {
//            if (returnbatchItemList.isNotEmpty()) {
//                callReturnAPI(returnbatchItemList)
//            } else {
//                showMessage("You haven't Return anything")
//            }
//        }
//    }
//    /**
//     * Updates the summary card with subtotal, tax, and total
//     */
//    private fun updateSummaryCard(subtotal: Double, tax: Double, total: Double, discount: Double = 0.0) {
//        // Round values
//        val roundedSubtotal = BigDecimal.valueOf(subtotal).setScale(0, RoundingMode.HALF_UP)
//        val roundedTax = BigDecimal.valueOf(tax).setScale(0, RoundingMode.HALF_UP)
//        val roundedTotal = BigDecimal.valueOf(total).setScale(0, RoundingMode.HALF_UP)
//
//        // Update summary card TextViews
//        binding.tvSubtotalValue.text = NumberFormatter().formatPrice(
//            roundedSubtotal.toPlainString(),
//            localizationData
//        )
//
//        binding.tvTaxValue.text = NumberFormatter().formatPrice(
//            roundedTax.toPlainString(),
//            localizationData
//        )
//
//        binding.tvTotalValue.text = NumberFormatter().formatPrice(
//            roundedTotal.toPlainString(),
//            localizationData
//        )
//
//        // Show/hide discount row
//        if (discount > 0.0) {
//            binding.discountSummaryRow.isVisible = true
//            binding.tvDiscountValue.text = NumberFormatter().formatPrice(
//                String.format(Locale.US, "%.2f", discount),
//                localizationData
//            )
//        } else {
//            binding.discountSummaryRow.isVisible = false
//        }
//    }
//
//
//    // Converts "16.5", "16,5", "16.50%", or "165" -> "16.5", and rounds "18.02" -> "18"
//    private fun formatTaxForDisplay(raw: Any?): String {
//        val s0 = raw?.toString()?.trim().orEmpty()
//        if (s0.isEmpty()) return "0"
//
//        // keep digits and one decimal separator; accept comma or dot
//        val s1 = s0.replace(Regex("[^0-9.,]"), "").replace(',', '.')
//        if (s1.isEmpty() || s1 == ".") return "0"
//
//        // already has decimal separator — format nicely
//        if (s1.contains('.')) {
//            return try {
//                val value = BigDecimal(s1)
//                // ✅ Round to nearest integer
//                val rounded = value.setScale(0, RoundingMode.HALF_UP)
//                rounded.toPlainString()
//            } catch (_: Exception) {
//                s1
//            }
//        }
//
//        // no decimal point -> legacy value (e.g., 165 should be 16.5)
//        val n = s1.toLongOrNull() ?: return s1
//
//        // Heuristic: older code multiplied % by 10 (16.5 -> 165)
//        // If your data was multiplied by 100 instead, change 10.0 to 100.0 below.
//        val scaled = n / 10.0
//
//        // ✅ Round to nearest integer
//        return BigDecimal.valueOf(scaled).setScale(0, RoundingMode.HALF_UP).toPlainString()
//    }
//
//
//    /** Purchased (sold) qty for a given sales_item_id (ceil). */
//    private fun purchasedQtyFor(salesItemId: Int): Int {
//        val q = returnItemData.sales_items.orEmpty().firstOrNull { it.id == salesItemId }?.quantity
//            ?: 0.0
//        return kotlin.math.ceil(q).toInt()
//    }
//
//    private fun buildReplaceLines(): List<ReturnedItem> {
//
//        // 1️⃣ Aggregate defect info per sales_item_id from live batch list
//        val defectMap: Map<Int, Pair<Int, Int>> = returnbatchItemList
//            .groupBy { it.sales_item_id }
//            .mapValues { (_, batches) ->
//                val totalBoxes = batches.sumOf { it.defective_boxes ?: 0 }
//                val totalPacks = batches.sumOf { it.defective_bottles ?: 0 }
//                totalBoxes to totalPacks
//            }
//
//        val output = mutableListOf<ReturnedItem>()
//
//        // 2️⃣ Items saved in local cart (user pressed pencil/save) → always send
//        val cartLines = LocalReturnCartHelper.getCartItems(this)
//        if (cartLines.isNotEmpty()) {
//
//            cartLines.forEach { line ->
//                val (boxes, packs) = defectMap[line.id] ?: (0 to 0)
//
//                output.add(
//                    ReturnedItem(
//                        id = line.id,
//                        return_quantity = line.return_quantity,  // qty user confirmed
//                        defective_boxes = boxes,                // total boxes from all batches
//                        defective_bottles = packs               // total packs from all batches
//                    )
//                )
//            }
//            return output
//        }
//
//        // 3️⃣ No cart, but we have edits in batches → derive qty + defects from batches
//        if (defectMap.isNotEmpty()) {
//            // sales_item_id -> total Qty from UI
//            val qtyMap = returnbatchItemList
//                .groupBy { it.sales_item_id }
//                .mapValues { (_, batches) ->
//                    batches.sumOf { it.return_quantity ?: 0 }
//                }
//
//            defectMap.forEach { (salesItemId, boxesPacks) ->
//                val (boxes, packs) = boxesPacks
//                val userQty = qtyMap[salesItemId] ?: 0
//
//                output.add(
//                    ReturnedItem(
//                        id = salesItemId,
//                        return_quantity = userQty,
//                        defective_boxes = boxes,
//                        defective_bottles = packs
//                    )
//                )
//            }
//
//            // If we want to send only rows where user actually entered something:
//            return output.filter {
//                (it.defective_boxes ?: 0) > 0 ||
//                        (it.defective_bottles ?: 0) > 0 ||
//                        (it.return_quantity ?: 0) > 0
//            }
//        }
//
//        // 4️⃣ Fallback: no edits at all → return full invoice with 0 defects
//        val detailed = returnItemData.sales_items.orEmpty()
//        detailed.forEach { si ->
//            output.add(
//                ReturnedItem(
//                    id = si.id,
//                    return_quantity = kotlin.math.ceil(si.quantity).toInt(),
//                    defective_boxes = 0,
//                    defective_bottles = 0
//                )
//            )
//        }
//
//        return output
//    }
//
//
//    private fun callReturnAPI(returnbatchItemList: MutableList<BatchReturnItem>) {
//        val savedItems = buildReplaceLines()
//        if (savedItems.isEmpty()) {
//            showMessage("No items saved for return.")
//            return
//        }
//        if (reasonid != -1) {
//            val return_data = ReturnSaleReq(
//                store_id = storeid,
//                store_manager_id = store_manager_id.toInt(),
//                reason_id = reasonid,
//                sales_id = returnItemData.id,
//                returned_items = savedItems
//            )
//            returnsale_viewmodel.callReturnSalesSubmitApi(
//                return_data, this@SearchReturnProductActivity
//            )
//            LocalReturnCartHelper.clearCart(this)
//        } else {
//            showMessage("please select any reason for return")
//        }
//    }
//
//    private fun getReturnDateTime(): String {
//
//        val zone = localizationData.timezone
//        lateinit var timezone: String
//
//        if (zone == "IST") {
//            timezone = "Asia/Kolkata"
//        } else if (zone == "CAT") {
//            timezone = "Africa/Lusaka"
//        } else {
//            timezone = "Africa/Lusaka"
//        }
//
//        val calendar = Calendar.getInstance()
//
//        // Set the time zone to Zambia (Africa/Lusaka)
//        val zambiaTimeZone = TimeZone.getTimeZone(timezone)
//        calendar.timeZone = zambiaTimeZone
//
//        val currentDateTime = calendar.time
//
//        val dateFormat = SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.getDefault())
//        dateFormat.timeZone = zambiaTimeZone
//
//        val formattedDateTime = dateFormat.format(currentDateTime)
//
//        return formattedDateTime
//
//    }
//
//    private fun setToolbarImage() {
//        val organisation_data = OrganisationDetailsHelper(this).getOrganisationData()
//
//        Glide.with(this).load(organisation_data.image_url + organisation_data.fabicon)
//            .fitCenter() // Add center crop
//            .placeholder(R.drawable.mlogo) // Add a placeholder drawable
//            .error(R.drawable.mlogo) // Add an error drawable (if needed)
//            .into(binding.image)
//    }
//
//
//    //development
//    private fun preparePositemRCV() {
//
//        binding.positemRcv.apply {
//            layoutManager = LinearLayoutManager(
//                this@SearchReturnProductActivity, RecyclerView.VERTICAL, false
//            )
//        }
//    }
//
//    private fun enableBackButton() {
//        setSupportActionBar(binding.toolbar)
//        //actionbar
//        val actionbar = supportActionBar
//        //set actionbar title
//        actionbar!!.title = "New Activity"
//        //set back button
//        actionbar.setDisplayHomeAsUpEnabled(true)
//        supportActionBar?.setHomeAsUpIndicator(R.drawable.svg_back_arrow_white)
//    }
//
//
//    override fun onSupportNavigateUp(): Boolean {
//        onBackPressed()
//        return true
//    }
//
//    private fun showMessage(msg: String) {
//        Toast.makeText(this@SearchReturnProductActivity, msg, Toast.LENGTH_SHORT).show()
//    }
//
//
//    override fun onReturnQuantityChange(position: Int, newQuantity: Int) {
//        Log.d("QUANTITY_CHANGE_DEBUG", "========== onReturnQuantityChange ==========")
//        Log.d("QUANTITY_CHANGE_DEBUG", "position: $position")
//        Log.d("QUANTITY_CHANGE_DEBUG", "newQuantity: $newQuantity")
//        returnItemList[position].return_quantity = newQuantity
//        returnItemList[position].refund_amount = newQuantity * returnItemList[position].retail_price
//
//        Log.d("QUANTITY_CHANGE_DEBUG", "Calling recalculateTotals()")
//        // Trigger real-time price calculation
//        recalculateTotals()
//    }
//
//    // ✅ FIXED: Now shows summary card even when no items are selected for return
//    private fun recalculateTotals() {
//        var subtotal = 0.0
//        var taxAmount = 0.0
//
//        fun df(value: Double, decimalPlaces: Int = 0): Double {
//            val pattern = if (decimalPlaces == 0) "#" else "#.${"#".repeat(decimalPlaces)}"
//            val decimalFormat = DecimalFormat(pattern)
//            decimalFormat.roundingMode = RoundingMode.HALF_UP
//            return decimalFormat.format(value).toDouble()
//        }
//
//        // ❌ DON'T show summary card here (only for already returned invoices)
//        // binding.summaryCard.isVisible = false  // Keep it hidden
//
//        // ✅ Keep showing old payment card layout
//        binding.relativeLayout.isVisible = true
//        binding.relativeLayout2.isVisible = true
//
//        Log.d("TAX_FIX_DEBUG", "========== recalculateTotals() START ==========")
//        Log.d("TAX_FIX_DEBUG", "returnItemList.size: ${returnItemList.size}")
//
//        // ✅ DEBUG: Check tax value from returnItemData
//        Log.d("TAX_FIX_DEBUG", "returnItemData.tax: '${returnItemData.tax}'")
//        val taxPercentage = returnItemData.tax.toDoubleOrNull() ?: 0.0
//        Log.d("TAX_FIX_DEBUG", "taxPercentage parsed: $taxPercentage")
//
//        // Check if any items have been selected for return
//        val hasReturnItems = returnItemList.any {
//            !it.readonlyMode && !it.isExpired && it.return_quantity > 0
//        }
//
//        if (hasReturnItems) {
//            // User has selected items - calculate based on selected items
//            returnItemList.forEachIndexed { index, item ->
//                Log.d("TAX_FIX_DEBUG", "--- Item $index ---")
//                Log.d("TAX_FIX_DEBUG", "  product_name: ${item.product_name}")
//                Log.d("TAX_FIX_DEBUG", "  retail_price: ${item.retail_price}")
//                Log.d("TAX_FIX_DEBUG", "  return_quantity: ${item.return_quantity}")
//                Log.d("TAX_FIX_DEBUG", "  readonlyMode: ${item.readonlyMode}")
//                Log.d("TAX_FIX_DEBUG", "  isExpired: ${item.isExpired}")
//
//                if (!item.readonlyMode && !item.isExpired && item.return_quantity > 0) {
//                    val retailPrice = item.retail_price
//                    val qty = item.return_quantity
//
//                    // ✅ NEW CALCULATION LOGIC
//                    // Calculate tax-exclusive price: price / (1 + tax%)
//                    // Example: 5000 / (1 + 0.18) = 5000 / 1.18 = 4237.288135593220
//                    val divisor = 1 + (taxPercentage / 100.0)
//                    Log.d("TAX_FIX_DEBUG", "  divisor (1 + tax/100): $divisor")
//
//                    val taxExclusivePrice = retailPrice / divisor
//                    Log.d("TAX_FIX_DEBUG", "  taxExclusivePrice = $retailPrice / $divisor = $taxExclusivePrice")
//
//                    // Calculate subtotal: tax-exclusive price × quantity
//                    // Example: 4237.288135593220 × 300 = 1,271,186.440677966
//                    val itemSubtotal = taxExclusivePrice * qty
//                    Log.d("TAX_FIX_DEBUG", "  itemSubtotal (before adding) = $taxExclusivePrice × $qty = $itemSubtotal")
//
//                    subtotal += itemSubtotal
//                    Log.d("TAX_FIX_DEBUG", "  subtotal (running total): $subtotal")
//
//                    // Calculate tax: (retail_price - tax_exclusive_price) × quantity
//                    val taxPerUnit = retailPrice - taxExclusivePrice
//                    Log.d("TAX_FIX_DEBUG", "  taxPerUnit = $retailPrice - $taxExclusivePrice = $taxPerUnit")
//
//                    val itemTax = taxPerUnit * qty
//                    Log.d("TAX_FIX_DEBUG", "  itemTax = $taxPerUnit × $qty = $itemTax")
//
//                    taxAmount += itemTax
//                    Log.d("TAX_FIX_DEBUG", "  taxAmount (running total): $taxAmount")
//
//                    Log.d("TAX_FIX_DEBUG", "  ✅ INCLUDED in calculation")
//                } else {
//                    Log.d("TAX_FIX_DEBUG", "  ❌ SKIPPED")
//                }
//            }
//
//            Log.d("TAX_FIX_DEBUG", "FINAL CALCULATED subtotal (before rounding): $subtotal")
//            Log.d("TAX_FIX_DEBUG", "FINAL CALCULATED taxAmount (before rounding): $taxAmount")
//
//            // ✅ Round subtotal to nearest whole number (1,271,186.4 → 1,271,186)
//            val roundedSubtotal = BigDecimal.valueOf(subtotal)
//                .setScale(0, RoundingMode.HALF_UP)
//
//            val roundedTax = BigDecimal.valueOf(taxAmount)
//                .setScale(0, RoundingMode.HALF_UP)
//
//            val grandTotal = roundedSubtotal.add(roundedTax)
//
//            Log.d("TAX_FIX_DEBUG", "ROUNDED subtotal: $roundedSubtotal")
//            Log.d("TAX_FIX_DEBUG", "ROUNDED tax: $roundedTax")
//            Log.d("TAX_FIX_DEBUG", "GRAND TOTAL: $grandTotal")
//
//            binding.subtotal.setText(roundedSubtotal.toPlainString())
//            binding.taxAmount.setText(roundedTax.toPlainString())
//            binding.alltotalAmount.setText(grandTotal.toPlainString())
//
//            // ✅ Update formatted display fields as well
//            binding.tvSubtotalValue.text = NumberFormatter().formatPrice(
//                roundedSubtotal.toPlainString(), localizationData
//            )
//            binding.tvTaxValue.text = NumberFormatter().formatPrice(
//                roundedTax.toPlainString(), localizationData
//            )
//            binding.tvTotalValue.text = NumberFormatter().formatPrice(
//                grandTotal.toPlainString(), localizationData
//            )
//
//        } else {
//            // No items selected - show original invoice totals
//            Log.d("TAX_FIX_DEBUG", "No items selected - showing original invoice totals")
//
//            // ✅ Convert Int to Double directly (since data class fields are Int)
//            val subtotalValue = returnItemData.sub_total.toDouble()
//            val taxValue = returnItemData.tax_amount.toDouble()
//            val grandValue = returnItemData.grand_total.toDouble()
//
//            Log.d("TAX_FIX_DEBUG", "Original invoice - subtotal: $subtotalValue")
//            Log.d("TAX_FIX_DEBUG", "Original invoice - tax: $taxValue")
//            Log.d("TAX_FIX_DEBUG", "Original invoice - grand total: $grandValue")
//
//            val roundedSubtotal = BigDecimal.valueOf(subtotalValue)
//                .setScale(0, RoundingMode.HALF_UP)
//
//            val roundedTax = BigDecimal.valueOf(taxValue)
//                .setScale(0, RoundingMode.HALF_UP)
//
//            val roundedGrandTotal = BigDecimal.valueOf(grandValue)
//                .setScale(0, RoundingMode.HALF_UP)
//
//            binding.subtotal.setText(roundedSubtotal.toPlainString())
//            binding.taxAmount.setText(roundedTax.toPlainString())
//            binding.alltotalAmount.setText(roundedGrandTotal.toPlainString())
//
//            // ✅ Update formatted display fields
//            binding.tvSubtotalValue.text = NumberFormatter().formatPrice(
//                roundedSubtotal.toPlainString(), localizationData
//            )
//            binding.tvTaxValue.text = NumberFormatter().formatPrice(
//                roundedTax.toPlainString(), localizationData
//            )
//            binding.tvTotalValue.text = NumberFormatter().formatPrice(
//                roundedGrandTotal.toPlainString(), localizationData
//            )
//        }
//
//        Log.d("TAX_FIX_DEBUG", "========== recalculateTotals() END ==========")
//    }
//
//
//
//
//    private fun showSucessDialog(msg: String, returnSaleRes: ReturnSaleRes) {
//
//        val dialog = Dialog(this)
//        dialog.setContentView(R.layout.pos_sucess_dialog)
//        dialog.setCancelable(false)
//        dialog.window?.setLayout(
//            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
//        )
//        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
//        dialog.setCanceledOnTouchOutside(false)
//
//        val confirm = dialog.findViewById<MaterialButton>(R.id.prefer_confirm)
//        val logoutMsg = dialog.findViewById<TextView>(R.id.logout_msg)
//        val logoutImg = dialog.findViewById<ImageView>(R.id.dialog_logo)
//        val print_receipt = dialog.findViewById<MaterialButton>(R.id.print_receipt)
//
//        logoutMsg.text = msg
//        logoutMsg.textSize = 16F
//
//        confirm.setOnClickListener {
//            dialog.dismiss()
//
//            val intent = Intent(this@SearchReturnProductActivity, MPOSDashboardActivity::class.java)
//            startActivity(intent)
//            finish()
//        }
//
//        print_receipt.setOnClickListener {
//
//            printerUtil?.printReturnReceiptData(returnSaleRes)
//
//        }
//        dialog.show()
//
//    }
//
//
//    fun dismissKeyboard(view: View) {
//        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
//        imm.hideSoftInputFromWindow(view.windowToken, 0)
//    }
//
//
//    override fun onBackPressed() {
//        super.onBackPressed()
//    }
//
//    override fun onResume() {
//        super.onResume()
//        printerUtil?.registerBatteryReceiver()
//    }
//
//    override fun onPause() {
//        super.onPause()
//        printerUtil?.unregisterBatteryReceiver()
//    }
//
//}
