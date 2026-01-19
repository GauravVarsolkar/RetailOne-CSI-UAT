package com.retailone.pos.ui.Activity.DashboardActivity

import NumberFormatter
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import com.retailone.pos.adapter.ReturnSalesItemBatchAdapter
import com.retailone.pos.adapter.SalesListAdapter
import com.retailone.pos.databinding.ActivityReturnSaleBinding
import com.retailone.pos.databinding.ActivitySearchReturnProductBinding
import com.retailone.pos.interfaces.OnReturnQuantityChangeListener
import com.retailone.pos.localstorage.DataStore.LoginSession
import com.retailone.pos.localstorage.SharedPreference.LocalReturnCartHelper
import com.retailone.pos.localstorage.SharedPreference.LocalizationHelper
import com.retailone.pos.localstorage.SharedPreference.OrganisationDetailsHelper
import com.retailone.pos.models.LocalizationModel.LocalizationData
import com.retailone.pos.models.ReplaceModel.ReplaceReturnedItem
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
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.math.RoundingMode

import kotlin.math.log

class SearchReturnProductActivity : AppCompatActivity(), OnReturnQuantityChangeListener {

    lateinit var binding: ActivitySearchReturnProductBinding
    lateinit var returnsale_viewmodel: ReturnSalesDetailsViewmodel
    lateinit var returnSalesItemAdapter: ReturnSalesItemAdapter
    lateinit var salesListAdapter: SalesListAdapter
    var returnItemList = mutableListOf<SalesItem>()
    var returnReasonList: MutableList<ReturnReasonData> = mutableListOf()
    lateinit var returnItemData: ReturnItemData
    var reasonid = -1
    var storeid = 0
    var store_manager_id = "0"
    lateinit var localizationData: LocalizationData
    private var printerUtil: PrinterUtil? = null
    private var returnbatchItemList = mutableListOf<BatchReturnItem>()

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
            if (binding.searchBar.query.toString().trim() == "") {
                showMessage("Enter a valid Invoice ID")
            } else {
                //url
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
        //dev
        preparePositemRCV()
        //after new deve
        returnsale_viewmodel.callSaleReturnReasonApi(this)

        //dev
        returnsale_viewmodel.returnitem_liveData.observe(this) {
            if (it.data.isNotEmpty()) {
                val data = it.data[0]
                Log.d("INITIAL_TAX_DEBUG", "========== API RESPONSE ==========")
                Log.d("INITIAL_TAX_DEBUG", "invoice_id: ${data.invoice_id}")
                Log.d("INITIAL_TAX_DEBUG", "sub_total: ${data.sub_total}")
                Log.d("INITIAL_TAX_DEBUG", "tax (String): '${data.tax}'")
                Log.d("INITIAL_TAX_DEBUG", "tax_amount (String): '${data.tax_amount}'")
                Log.d("INITIAL_TAX_DEBUG", "tax_amount (toDouble): ${data.tax_amount.toDoubleOrNull()}")
                Log.d("INITIAL_TAX_DEBUG", "grand_total: ${data.grand_total}")
                Log.d("INITIAL_TAX_DEBUG", "total_refunded_amount: ${data.total_refunded_amount}")
                Log.d("INITIAL_TAX_DEBUG", "==================================")
                if (it.data[0].total_refunded_amount > 0) {
                    showMessage("This invoice has already been returned and cannot be returned again.")
                    returnItemData = it.data[0]
                    returnItemList = it.data[0].salesItems.toMutableList()
                    returnSalesItemAdapter =
                        ReturnSalesItemAdapter(it.data, this@SearchReturnProductActivity, this) {
                            Log.d("rtn", it.toString())
                            returnbatchItemList = it.toMutableList()

                        }
                    binding.positemRcv.adapter = returnSalesItemAdapter
                    binding.positemRcv.isVisible = true
                    binding.addproductLayout.isVisible = false
                    binding.reasonLayout.isVisible = false
                    binding.paymentcard.isVisible = false
                    // ✅ Use API values directly (already correct from backend)
                    val subtotalValue = it.data[0].sub_total
                    val taxValue = it.data[0].tax_amount.toDoubleOrNull() ?: 0.0
                    val grandValue = it.data[0].grand_total.toDoubleOrNull() ?: 0.0

                    binding.subtotal.setText(String.format("%.2f", subtotalValue))

                    val taxDisplay = formatTaxForDisplay(it.data[0].tax)
                    binding.taxfield.setText("(+) Tax @$taxDisplay")

                    binding.taxAmount.setText(String.format("%.2f", taxValue))
                    binding.alltotalAmount.setText(String.format("%.2f", grandValue))

                    binding.relativeLayout.isVisible = false
                    binding.relativeLayout2.isVisible = false/*  showMessage("This invoice has already been returned and cannot be returned again.")

                      binding.positemRcv.isVisible = false
                      binding.addproductLayout.isVisible = true
                      binding.reasonLayout.isVisible = false

                      binding.relativeLayout.isVisible = false
                      binding.relativeLayout2.isVisible = false

                      // ✅ Automatically return to previous screen
                      Handler(Looper.getMainLooper()).postDelayed({
                          finish()
                      }, 1500) // Delay to allow user to see message (optional)*/
                } else {
                    returnItemData = it.data[0]
                    returnItemList = it.data[0].salesItems.toMutableList()
                    returnSalesItemAdapter =
                        ReturnSalesItemAdapter(it.data, this@SearchReturnProductActivity, this) {
                            Log.d("rtn", it.toString())
                            returnbatchItemList = it.toMutableList()
                        }
                    binding.positemRcv.adapter = returnSalesItemAdapter
                    binding.positemRcv.isVisible = true
                    binding.addproductLayout.isVisible = false
                    binding.reasonLayout.isVisible = true

                    binding.relativeLayout.isVisible = true
                    binding.relativeLayout2.isVisible = true
                    binding.paymentcard.isVisible = false
                    val subtotalValue = it.data[0].sub_total
                    val taxValue = it.data[0].tax_amount.toDoubleOrNull() ?: 0.0
                    val grandValue = it.data[0].grand_total.toDoubleOrNull() ?: 0.0

                    // Round subtotal to nearest whole number
                    val roundedSubtotal = BigDecimal.valueOf(subtotalValue)
                        .setScale(0, RoundingMode.HALF_UP)

                    // Round tax to nearest whole number
                    val roundedTax = BigDecimal.valueOf(taxValue)
                        .setScale(0, RoundingMode.HALF_UP)

                    binding.subtotal.setText(roundedSubtotal.toPlainString())

                    val taxDisplay = formatTaxForDisplay(it.data[0].tax)
                    binding.taxfield.setText("(+) Tax @$taxDisplay")

                    binding.taxAmount.setText(roundedTax.toPlainString())
                    binding.alltotalAmount.setText(NumberFormatter().formatPrice(grandValue.toString(), localizationData))
                }

            } else {
                showMessage("No Invoice Found")

                binding.positemRcv.isVisible = false
                binding.addproductLayout.isVisible = true
                binding.reasonLayout.isVisible = false
                binding.relativeLayout.isVisible = false
                binding.relativeLayout2.isVisible = false

            }
        }

        returnsale_viewmodel.returnsalesubmit_liveData.observe(this) {

            if (it.status == 1) {
                //showMessage(it.message)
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
            //val default_data = ExpenseCategoryData("Others", "", 0, 1, "")
            // val categorylist = categorydata?.data?.toMutableList()
            // categoryList.clear()
            // categoryList = it?.data?.toMutableList() ?: mutableListOf()
            // categoryList.add(default_data)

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
            // vendorRegisterViewModel.getNewDistrictData(it.states.get(position).id)
            // binding.districtEdit.setText("",false)
            //binding.othCategoryLayout.isVisible = categoryList[position].category_name=="Others"

            //            if (categoryList[position].category_name == "Others") {
            //                binding.othCategoryLayout.isVisible = true
            //                catType = "OTH"
            //                catValue = "" // value from edit text
            //            } else {
            //                binding.othCategoryLayout.isVisible = false
            //                catType = "NORMAL"
            //                catValue = categoryList[position].category_name
            //
            //            }
        }


        binding.nextlayout.setOnClickListener {

            //            Log.d("sdf",returnItemList.toString())
            //
            //            if (returnItemList.isNotEmpty()) {
            //                if (!returnItemList.all { it.return_quantity.toInt() == 0 }) {
            //                    // val intent = Intent(this@PointOfSaleActivity,PointofSaleDetailsActivity::class.java)
            //                    //  intent.putExtra("saleitem",addtocartres)
            //                    // startActivity(intent)
            //                   callReturnAPI()
            //                }else{
            //                    showMessage("You haven't Return anything")
            //                }
            //            }else{
            //                showMessage("No data to return")
            //            }

            if (returnbatchItemList.isNotEmpty()) {
                callReturnAPI(returnbatchItemList)
            } else {
                showMessage("You haven't Return anything")
            }


        }


    }

    // Converts "16.5", "16,5", "16.50%", or "165" -> "16.5"
    private fun formatTaxForDisplay(raw: Any?): String {
        val s0 = raw?.toString()?.trim().orEmpty()
        if (s0.isEmpty()) return "0"

        // keep digits and one decimal separator; accept comma or dot
        val s1 = s0.replace(Regex("[^0-9.,]"), "").replace(',', '.')
        if (s1.isEmpty() || s1 == ".") return "0"

        // already has decimal separator — format nicely
        if (s1.contains('.')) {
            return try {
                BigDecimal(s1).stripTrailingZeros().toPlainString()
            } catch (_: Exception) {
                s1
            }
        }

        // no decimal point -> legacy value (e.g., 165 should be 16.5)
        val n = s1.toLongOrNull() ?: return s1

        // Heuristic: older code multiplied % by 10 (16.5 -> 165)
        // If your data was multiplied by 100 instead, change 10.0 to 100.0 below.
        val scaled = n / 10.0
        return DecimalFormat("#.##").format(scaled)
    }

    /** Purchased (sold) qty for a given sales_item_id (ceil). */
    private fun purchasedQtyFor(salesItemId: Int): Int {
        val q = returnItemData.sales_items.orEmpty().firstOrNull { it.id == salesItemId }?.quantity
            ?: 0.0
        return kotlin.math.ceil(q).toInt()
    }

    /** Build lines for ReplaceSaleReq.returned_items with defectives from user selections. */
//    private fun buildReplaceLines(): List<ReturnedItem> {
//
//        // ---- 1. Build defect aggregation (boxes + packs) from the live edited batch list ----
//        // returnbatchItemList comes from adapter callback (updated every edit).
//        // We group by sales_item_id and sum:
//        //  - batch_return_quantity => totalBoxes (No. of Box)
//        //  - return_quantity       => totalPacks (No. of Packs)
//        val defectMap: Map<Int, Pair<Int, Int>> = returnbatchItemList
//            .groupBy { it.sales_item_id }
//            .mapValues { (_, batches) ->
//                val totalBoxes = batches.sumOf { it.batch_return_quantity }
//                val totalPacks = batches.sumOf { (it.return_quantity ?: 0) }
//                totalBoxes to totalPacks
//            }
//
//        // ---- 2. Get saved cart lines (these are the items user confirmed) ----
//        val cartLines = LocalReturnCartHelper.getCartItems(this)
//
//        val output = mutableListOf<ReturnedItem>()
//
//        if (cartLines.isNotEmpty()) {
//            // Merge cart (which tells us which items are being returned)
//            // + latest defect info (boxes/packs) from defectMap
//            cartLines.forEach { line ->
//                val (boxes, packs) = defectMap[line.id] ?: (0 to 0)
//                val userQty = line.return_quantity
//
//                output.add(
//                    ReturnedItem(
//                        id = line.id,
//                        // keep your existing logic: send purchased qty back as return_quantity
//                        return_quantity = userQty,
//                        defective_boxes = boxes,
//                        defective_bottles = packs
//                    )
//                )
//            }
//            return output
//        }
//
//        // ---- 3. If nothing saved in cart but we still have batch edits (boxes/packs), send those ----
//        if (defectMap.isNotEmpty()) {
//            defectMap.forEach { (salesItemId, pair) ->
//                val (boxes, packs) = pair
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
//            // keep only rows where user actually entered some defective info
//            return output.filter {
//                (it.defective_boxes ?: 0) > 0 || (it.defective_bottles ?: 0) > 0
//            }
//        }
//
//        // ---- 4. Fallback: no cart, no batch edits. Send everything with 0 defects ----
//        val detailed = returnItemData.sales_items.orEmpty()
//        if (detailed.isNotEmpty()) {
//            detailed.forEach { si ->
//                output.add(
//                    ReturnedItem(
//                        id = si.id,
//                        return_quantity = kotlin.math.ceil(si.quantity).toInt(),  // purchased qty
//                        defective_boxes = 0,
//                        defective_bottles = 0
//                    )
//                )
//            }
//        }
//
//        return output
//    }

    private fun buildReplaceLines(): List<ReturnedItem> {

        // 1️⃣ Aggregate defect info per sales_item_id from live batch list
        val defectMap: Map<Int, Pair<Int, Int>> = returnbatchItemList
            .groupBy { it.sales_item_id }
            .mapValues { (_, batches) ->
                val totalBoxes = batches.sumOf { it.defective_boxes ?: 0 }
                val totalPacks = batches.sumOf { it.defective_bottles ?: 0 }
                totalBoxes to totalPacks
            }

        val output = mutableListOf<ReturnedItem>()

        // 2️⃣ Items saved in local cart (user pressed pencil/save) → always send
        val cartLines = LocalReturnCartHelper.getCartItems(this)
        if (cartLines.isNotEmpty()) {

            cartLines.forEach { line ->
                val (boxes, packs) = defectMap[line.id] ?: (0 to 0)

                output.add(
                    ReturnedItem(
                        id = line.id,
                        return_quantity = line.return_quantity,  // qty user confirmed
                        defective_boxes = boxes,                // total boxes from all batches
                        defective_bottles = packs               // total packs from all batches
                    )
                )
            }
            return output
        }

        // 3️⃣ No cart, but we have edits in batches → derive qty + defects from batches
        if (defectMap.isNotEmpty()) {
            // sales_item_id -> total Qty from UI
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

            // If we want to send only rows where user actually entered something:
            return output.filter {
                (it.defective_boxes ?: 0) > 0 ||
                        (it.defective_bottles ?: 0) > 0 ||
                        (it.return_quantity ?: 0) > 0
            }
        }

        // 4️⃣ Fallback: no edits at all → return full invoice with 0 defects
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
            /*val gson = Gson()
            val json = gson.toJson(return_data)
            Log.d("req", json)*/
            LocalReturnCartHelper.clearCart(this)
        } else {
            showMessage("please select any reason for return")
        }
    }

    private fun getReturnDateTime(): String {

        val zone = localizationData.timezone
        lateinit var timezone: String

        if (zone == "IST") {
            timezone = "Asia/Kolkata"
        } else if (zone == "CAT") {
            timezone = "Africa/Lusaka"
        } else {
            timezone = "Africa/Lusaka"
        }


        //        val calendar = Calendar.getInstance()
        //
        //        val dateFormat = SimpleDateFormat("dd-MM-yyyy hh:mm a", Locale.getDefault())
        //        val currentDateTime = calendar.time
        //        val formattedDateTime = dateFormat.format(currentDateTime)
        //
        //        return formattedDateTime


        val calendar = Calendar.getInstance()

        // Set the time zone to Zambia (Africa/Lusaka)
        val zambiaTimeZone = TimeZone.getTimeZone(timezone)
        calendar.timeZone = zambiaTimeZone

        val currentDateTime = calendar.time

        val dateFormat = SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.getDefault())
        dateFormat.timeZone = zambiaTimeZone

        val formattedDateTime = dateFormat.format(currentDateTime)

        return formattedDateTime

    }

    private fun setToolbarImage() {
        val organisation_data = OrganisationDetailsHelper(this).getOrganisationData()

        Glide.with(this).load(organisation_data.image_url + organisation_data.fabicon)
            .fitCenter() // Add center crop
            .placeholder(R.drawable.mlogo) // Add a placeholder drawable
            .error(R.drawable.mlogo) // Add an error drawable (if needed)
            .into(binding.image)
    }


    //development
    private fun preparePositemRCV() {

        binding.positemRcv.apply {
            layoutManager = LinearLayoutManager(
                this@SearchReturnProductActivity, RecyclerView.VERTICAL, false
            )
        }
    }

    private fun enableBackButton() {
        setSupportActionBar(binding.toolbar)
        //actionbar
        val actionbar = supportActionBar
        //set actionbar title
        actionbar!!.title = "New Activity"
        //set back button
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


    /*override fun onReturnQuantityChange(position: Int, newQuantity: Int) {
        returnItemList[position].return_quantity= newQuantity
        returnItemList[position].refund_amount= newQuantity*returnItemList[position].retail_price



        var refundTotal = 0.0

        returnItemList.forEach {
            if (it.refund_amount != 0.0) {
                refundTotal += it.refund_amount
            }
        }


        binding.rlPrice2.text =NumberFormatter().formatPrice(refundTotal.toString()?:"-",localizationData)

    }*///harshada
    override fun onReturnQuantityChange(position: Int, newQuantity: Int) {
        Log.d("QUANTITY_CHANGE_DEBUG", "========== onReturnQuantityChange ==========")
        Log.d("QUANTITY_CHANGE_DEBUG", "position: $position")
        Log.d("QUANTITY_CHANGE_DEBUG", "newQuantity: $newQuantity")
        returnItemList[position].return_quantity = newQuantity
        returnItemList[position].refund_amount = newQuantity * returnItemList[position].retail_price

        Log.d("QUANTITY_CHANGE_DEBUG", "Calling recalculateTotals()")
        // Trigger real-time price calculation
        recalculateTotals()
    }

    private fun recalculateTotals() {
        var subtotal = 0.0
        var taxAmount = 0.0

        Log.d("TAX_FIX_DEBUG", "========== recalculateTotals() START ==========")
        Log.d("TAX_FIX_DEBUG", "returnItemList.size: ${returnItemList.size}")

        returnItemList.forEachIndexed { index, item ->
            Log.d("TAX_FIX_DEBUG", "--- Item $index ---")
            Log.d("TAX_FIX_DEBUG", "  product_name: ${item.product_name}")
            Log.d("TAX_FIX_DEBUG", "  retail_price: ${item.retail_price}")
            Log.d("TAX_FIX_DEBUG", "  tax_exclusive_price: ${item.tax_exclusive_price}")
            Log.d("TAX_FIX_DEBUG", "  return_quantity: ${item.return_quantity}")
            Log.d("TAX_FIX_DEBUG", "  readonlyMode: ${item.readonlyMode}")
            Log.d("TAX_FIX_DEBUG", "  isExpired: ${item.isExpired}")

            if (!item.readonlyMode && !item.isExpired && item.return_quantity > 0) {
                val taxExclusivePrice = item.tax_exclusive_price ?: item.retail_price
                val qty = item.return_quantity

                val itemSubtotal = taxExclusivePrice * qty
                subtotal += itemSubtotal

                val itemTax = (item.retail_price - taxExclusivePrice) * qty
                taxAmount += itemTax

                Log.d("TAX_FIX_DEBUG", "  ✅ INCLUDED in calculation")
                Log.d("TAX_FIX_DEBUG", "  taxExclusivePrice: $taxExclusivePrice")
                Log.d("TAX_FIX_DEBUG", "  itemSubtotal: $itemSubtotal")
                Log.d("TAX_FIX_DEBUG", "  itemTax: $itemTax")
            } else {
                Log.d("TAX_FIX_DEBUG", "  ❌ SKIPPED")
            }
        }

        Log.d("TAX_FIX_DEBUG", "FINAL subtotal: $subtotal")
        Log.d("TAX_FIX_DEBUG", "FINAL taxAmount: $taxAmount")
        Log.d("TAX_FIX_DEBUG", "========== recalculateTotals() END ==========")

        val roundedSubtotal = BigDecimal.valueOf(subtotal)
            .setScale(0, RoundingMode.HALF_UP)

        val roundedTax = BigDecimal.valueOf(taxAmount)
            .setScale(0, RoundingMode.HALF_UP)

        val grandTotal = roundedSubtotal.add(roundedTax)

        binding.subtotal.setText(roundedSubtotal.toPlainString())
        binding.taxAmount.setText(roundedTax.toPlainString())
        binding.alltotalAmount.setText(grandTotal.toPlainString())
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
        val logoutImg = dialog.findViewById<ImageView>(R.id.dialog_logo)
        val print_receipt = dialog.findViewById<MaterialButton>(R.id.print_receipt)

        logoutMsg.text = msg
        logoutMsg.textSize = 16F
        //logoutImg.setImageResource(R.drawable.svg_off)
        //logoutImg.scaleType = ImageView.ScaleType.FIT_CENTER

        // printerUtil?.printReceipt(pos_sale_data)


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
