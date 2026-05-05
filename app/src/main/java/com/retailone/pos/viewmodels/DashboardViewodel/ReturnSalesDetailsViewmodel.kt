package com.retailone.pos.viewmodels.DashboardViewodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel

import com.retailone.pos.models.ProgressModel.ProgressData
import com.retailone.pos.models.ReplaceModel.ReplaceSaleReq
import com.retailone.pos.models.ReturnSalesItemModel.ReturnItemReq
import com.retailone.pos.models.ReturnSalesItemModel.ReturnItemRes
import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleReqModel.ReturnSaleReq
import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleReqModel.SalesListRequest
import com.retailone.pos.models.ReturnSalesItemModel.ReturnSaleResModel.ReturnSaleRes
import com.retailone.pos.models.ReturnSalesItemModel.SalesReturnReasonModel.SalesReturnReasonRes
import com.retailone.pos.models.SalesListResponse
import com.retailone.pos.network.ApiClient
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.retailone.pos.models.ReplaceModel.ReturnSaleResMapper
import com.retailone.pos.models.ReplaceModel.ReturnSaleResRaw


class ReturnSalesDetailsViewmodel : ViewModel() {

    val returnitem_data = MutableLiveData<ReturnItemRes>()
    val returnitem_liveData: LiveData<ReturnItemRes>
        get() = returnitem_data

    val loading = MutableLiveData<ProgressData>()
    val loadingLiveData: LiveData<ProgressData>
        get() = loading

    val returnsalesubmit_data = MutableLiveData<ReturnSaleRes>()
    val returnsalesubmit_liveData: LiveData<ReturnSaleRes>
        get() = returnsalesubmit_data

    val salesreturnreason_data = MutableLiveData<SalesReturnReasonRes>()
    val salesreturnreason_liveData: LiveData<SalesReturnReasonRes>
        get() = salesreturnreason_data

    val salesListLiveData = MutableLiveData<SalesListResponse>()/*val salesList_liveData: LiveData<SalesReturnReasonRes>
        get() = salesListLiveData*/
    // val loading = MutableLiveData<ProgressData>()

    //    fun callSalesListApi(context: Context, storeId: String) {
//        loading.postValue(ProgressData(isProgress = true))
//
//        val request = SalesListRequest(store_id = storeId)
//
//        ApiClient().getApiService(context).getSalesList(days = 7, request)
//            .enqueue(object : Callback<SalesListResponse> {
//                override fun onResponse(
//                    call: Call<SalesListResponse>,
//                    response: Response<SalesListResponse>
//                ) {
//                    if (response.isSuccessful && response.body() != null) {
//                        salesListLiveData.postValue(response.body())
//                        loading.postValue(ProgressData(isProgress = false))
//                    } else {
//                        loading.postValue(
//                            ProgressData(
//                                isProgress = false,
//                                isMessage = true,
//                                message = "Failed to fetch sales list, try again"
//                            )
//                        )
//                    }
//                }
//
//                override fun onFailure(call: Call<SalesListResponse>, t: Throwable) {
//                    Log.e("SalesListAPI", "Error: ${t.localizedMessage}")
//                    loading.postValue(
//                        ProgressData(
//                            isProgress = false,
//                            isMessage = true,
//                            message = "Something went wrong: ${t.message}"
//                        )
//                    )
//                }
//            })
//    }
// handy for long bodies
    private fun logLong(tag: String, msg: String) {
        if (msg.length <= 4000) {
            Log.d(tag, msg)
            return
        }
        var i = 0
        while (i < msg.length) {
            val end = (i + 4000).coerceAtMost(msg.length)
            Log.d(tag, msg.substring(i, end))
            i = end
        }
    }


    fun callSalesListApi(context: Context, storeId: String) {
        loading.postValue(ProgressData(isProgress = true))

        val request = SalesListRequest(store_id = storeId)

        // optional: log the outgoing request
        val gsonPretty = GsonBuilder().setPrettyPrinting().create()
        logLong("SalesListAPIRequest", "days=7\nbody=\n${gsonPretty.toJson(request)}")

        ApiClient().getApiService(context).getSalesList(days = 7, request)
            .enqueue(object : Callback<SalesListResponse> {
                override fun onResponse(
                    call: Call<SalesListResponse>, response: Response<SalesListResponse>
                ) {
                    val code = response.code()
                    val headersStr = response.headers().toString()

                    if (response.isSuccessful && response.body() != null) {
                        val body = response.body()!!
                        val json = gsonPretty.toJson(body)

                        // --- print the response you are getting from API ---
                        logLong(
                            "SalesListAPIResponse",
                            "HTTP $code\nHeaders:\n$headersStr\nBody:\n$json"
                        )

                        salesListLiveData.postValue(body)
                        loading.postValue(ProgressData(isProgress = false))
                    } else {
                        val err = try {
                            response.errorBody()?.string()
                        } catch (e: Exception) {
                            "errorBody read failed: ${e.message}"
                        } ?: "null"

                        logLong(
                            "SalesListAPIResponse",
                            "HTTP $code (isSuccessful=${response.isSuccessful})\nHeaders:\n$headersStr\nErrorBody:\n$err"
                        )

                        loading.postValue(
                            ProgressData(
                                isProgress = false,
                                isMessage = true,
                                message = "Failed to fetch sales list, try again"
                            )
                        )
                    }
                }

                override fun onFailure(call: Call<SalesListResponse>, t: Throwable) {
                    Log.e("SalesListAPI", "Error: ${t.localizedMessage}", t)

                    // ✅ ADD THIS LINE - Post empty response so UI updates
                    salesListLiveData.postValue(
                        SalesListResponse(status = 0, message = "Error", data = emptyList())
                    )

                    loading.postValue(
                        ProgressData(
                            isProgress = false,
                            isMessage = true,
                            message = "Something went wrong: ${t.message}"
                        )
                    )
                }

            })
    }

    fun callreplaceSalesListApi(context: Context, storeId: String) {
        loading.postValue(ProgressData(isProgress = true))

        val request = SalesListRequest(store_id = storeId)

        ApiClient().getApiService(context).getReplaceSalesList(days = 7, request)
            .enqueue(object : Callback<SalesListResponse> {
                override fun onResponse(
                    call: Call<SalesListResponse>, response: Response<SalesListResponse>
                ) {
                    if (response.isSuccessful && response.body() != null) {
                        salesListLiveData.postValue(response.body())
                        loading.postValue(ProgressData(isProgress = false))
                    } else {
                        loading.postValue(
                            ProgressData(
                                isProgress = false,
                                isMessage = true,
                                message = "Failed to fetch sales list, try again"
                            )
                        )
                    }
                }

                override fun onFailure(call: Call<SalesListResponse>, t: Throwable) {
                    Log.e("SalesListAPI", "Error: ${t.localizedMessage}")
                    loading.postValue(
                        ProgressData(
                            isProgress = false,
                            isMessage = true,
                            message = "Something went wrong: ${t.message}"
                        )
                    )
                }
            })
    }


    fun callReturnSalesDetailsApi(returnItemReq: ReturnItemReq, context: Context) {
        loading.postValue(ProgressData(isProgress = true))
        Log.e("SalesListAPIRequest", "Request: ${returnItemReq}")
        ApiClient().getApiService(context).getReturnSalesItemAPI(returnItemReq)
            .enqueue(object : Callback<ReturnItemRes> {
                override fun onResponse(
                    call: Call<ReturnItemRes>, response: Response<ReturnItemRes>
                ) {
//                    Log.e("SalesListAPIResponse", "Response: ${response.body()}")
//                    Log.e("SalesListAPIResponseX", "Response: ${Gson().toJson(response.body())}")
                    if (response.isSuccessful && response.body() != null) {
                        returnitem_data.postValue(response.body())
                        loading.postValue(ProgressData(isProgress = false))
                    } else {
                        loading.postValue(
                            ProgressData(
                                isProgress = false,
                                isMessage = true,
                                message = "Failed to fetch data, Try again"
                            )
                        )
                    }
                }

                override fun onFailure(call: Call<ReturnItemRes>, t: Throwable) {
                    Log.d("rty", t.message.toString())
                    loading.postValue(
                        ProgressData(
                            isProgress = false, isMessage = true, message = "Something Went Wrong"
                        )
                    )
                }
            })
    }


    fun callReturnSalesSubmitApi(returnSaleReq: ReturnSaleReq, context: Context) {
        loading.postValue(ProgressData(isProgress = true))


        Log.e("SalesListAPIRequestreturn", "Request: ${returnSaleReq}")
        ApiClient().getApiService(context).getReturnSalesSubmitAPI(returnSaleReq)
            .enqueue(object : Callback<ReturnSaleRes> {
                override fun onResponse(
                    call: Call<ReturnSaleRes>, response: Response<ReturnSaleRes>
                ) {

                    if (response.isSuccessful && response.body() != null) {
                        returnsalesubmit_data.postValue(response.body())
                        loading.postValue(ProgressData(isProgress = false))
                    } else {
                        loading.postValue(
                            ProgressData(
                                isProgress = false,
                                isMessage = true,
                                message = "Failed to fetch data, Try again"
                            )
                        )
                    }
                }

                override fun onFailure(call: Call<ReturnSaleRes>, t: Throwable) {
                    Log.d("rty", t.message.toString())
                    loading.postValue(
                        ProgressData(
                            isProgress = false, isMessage = true, message = "Something Went Wrong"
                        )
                    )
                }
            })
    }/* fun callReplaceSaleApi(req: ReplaceSaleReq, context: Context) {
         loading.postValue(ProgressData(isProgress = true))

         Log.e("ReplaceSaleRequest", "Request: $req")
         ApiClient().getApiService(context).replaceSale(req).enqueue(object :
             Callback<ReturnSaleRes> {
             override fun onResponse(
                 call: Call<ReturnSaleRes>,
                 response: Response<ReturnSaleRes>
             ) {
                 if (response.isSuccessful && response.body() != null) {
                     returnsalesubmit_data.postValue(response.body())
                     loading.postValue(ProgressData(isProgress = false))
                 } else {
                     loading.postValue(
                         ProgressData(
                             isProgress = false,
                             isMessage = true,
                             message = "Failed to fetch data, Try again"
                         )
                     )
                 }
             }

             override fun onFailure(call: Call<ReturnSaleRes>, t: Throwable) {
                 Log.d("ReplaceSale", t.message.toString())
                 loading.postValue(ProgressData(isProgress = false, isMessage = true, message = "Something Went Wrong"))
             }
         })
     }
 */
// ReturnSalesDetailsViewmodel.kt

//
//    fun callReplaceSaleApi(req: ReplaceSaleReq, context: Context) {
//        loading.postValue(ProgressData(isProgress = true))
//
//        Log.e("ReplaceSaleRequest", "Request: $req")
//        ApiClient().getApiService(context).replaceSale(req)
//            .enqueue(object : Callback<ReturnSaleResRaw> {
//                override fun onResponse(
//                    call: Call<ReturnSaleResRaw>, response: Response<ReturnSaleResRaw>
//                ) {
//                    if (response.isSuccessful && response.body() != null) {
//                        val raw = response.body()!!
//                        val normalized: ReturnSaleRes =
//                            ReturnSaleResMapper.toReturnSaleRes(raw, Gson())
//
//                        returnsalesubmit_data.postValue(normalized)
//                        loading.postValue(ProgressData(isProgress = false))
//                    } else {
//                        loading.postValue(
//                            ProgressData(
//                                isProgress = false,
//                                isMessage = true,
//                                message = "Failed to fetch data, Try again"
//                            )
//                        )
//                    }
//                }
//
//                override fun onFailure(call: Call<ReturnSaleResRaw>, t: Throwable) {
//                    Log.d("ReplaceSale", t.message.toString())
//                    loading.postValue(
//                        ProgressData(
//                            isProgress = false, isMessage = true, message = "Something Went Wrong"
//                        )
//                    )
//                }
//            })
//    }


    fun callReplaceSaleApi(req: ReplaceSaleReq, context: Context) {
        loading.postValue(ProgressData(isProgress = true))
        Log.e("ReplaceSaleRequest", "Request: $req")

        ApiClient().getApiService(context).replaceSale(req)
            .enqueue(object : Callback<ReturnSaleResRaw> {
                override fun onResponse(
                    call: Call<ReturnSaleResRaw>, response: Response<ReturnSaleResRaw>
                ) {
                    val code = response.code()
                    val ct = response.headers()["Content-Type"]
                    val peek = try { response.raw().peekBody(2048).string() } catch (_: Exception) { null }

                    if (response.isSuccessful) {
                        val body = response.body()
                        // In your ViewModel or API response observer, add this log:
//                        Log.d("API_RAW_RESPONSE", "Raw JSON: ${Gson().toJson(response)}")
                        if (body == null) {
                            Log.e("ReplaceSale", "Empty body (HTTP $code). Peek=${peek?.take(200)}")
                            loading.postValue(
                                ProgressData(false, true, "Empty server response")
                            )
                            return
                        }

                        try {
                            val normalized: ReturnSaleRes =
                                ReturnSaleResMapper.toReturnSaleRes(body, Gson())
                            returnsalesubmit_data.postValue(normalized)
                            loading.postValue(ProgressData(isProgress = false))
                        } catch (e: Exception) {
                            Log.e("ReplaceSale", "JSON parse failed", e)
                            Log.e("ReplaceSale", "Peek=${peek?.take(300)}")
                            loading.postValue(
                                ProgressData(false, true, "Response parsing failed")
                            )
                        }
                    } else {
                        val err = try { response.errorBody()?.string() } catch (_: Exception) { null }
                        Log.e("ReplaceSale", "HTTP $code ct=$ct err=${err ?: peek}")
                        loading.postValue(
                            ProgressData(false, true, "Failed to fetch data, Try again ($code)")
                        )
                    }
                }

                override fun onFailure(call: Call<ReturnSaleResRaw>, t: Throwable) {
                    Log.e("ReplaceSale", "Network/IO error", t)
                    loading.postValue(
                        ProgressData(false, true, "Something Went Wrong")
                    )
                }
            })
    }



// ReturnSalesDetailsViewmodel.kt (or wherever callReplaceSaleApi lives)


// imports you need at the top of the file:


    fun callSaleReturnReasonApi(context: Context) {
        loading.postValue(ProgressData(isProgress = true))

        ApiClient().getApiService(context).getReturnReasonAPI()
            .enqueue(object : Callback<SalesReturnReasonRes> {
                override fun onResponse(
                    call: Call<SalesReturnReasonRes>, response: Response<SalesReturnReasonRes>
                ) {

                    if (response.isSuccessful && response.body() != null) {
                        salesreturnreason_data.postValue(response.body())
                        loading.postValue(ProgressData(isProgress = false))
                    } else {
                        loading.postValue(
                            ProgressData(
                                isProgress = false,
                                isMessage = true,
                                message = "Failed to fetch data, Try again"
                            )
                        )
                    }
                }

                override fun onFailure(call: Call<SalesReturnReasonRes>, t: Throwable) {
                    Log.d("rty", t.message.toString())
                    loading.postValue(
                        ProgressData(
                            isProgress = false, isMessage = true, message = "Something Went Wrong"
                        )
                    )
                }
            })
    }


}