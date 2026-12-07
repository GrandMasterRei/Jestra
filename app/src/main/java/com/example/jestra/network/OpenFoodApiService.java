package com.example.jestra.network;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.Query;
import retrofit2.http.Url;

public interface OpenFoodApiService {
    @Headers("User-Agent: JestraNutritionApp - Android - Version 1.0")
    @GET
    Call<FoodSearchResponse> searchFoodV2(
            @Url String fullUrl,
            @Query("search_terms") String searchTerms,
            @Query("sort_by") String sortBy,
            @Query("page_size") int pageSize,
            @Query("fields") String fields
    );

    @Headers("User-Agent: JestraNutritionApp - Android - Version 1.0")
    @GET
    Call<FoodSearchResponse.SingleProductResponse> getProductByBarcodeV2(
            @Url String fullProductUrl,
            @Query("fields") String fields
    );
}