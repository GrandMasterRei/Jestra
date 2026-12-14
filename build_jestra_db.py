import os
import sqlite3

DB_PATH = os.path.join("app", "src", "main", "assets", "databases", "jestra_foods.db")

TR_MAP = str.maketrans({
    "İ": "i", "I": "i", "ı": "i",
    "Ğ": "g", "ğ": "g",
    "Ü": "u", "ü": "u",
    "Ş": "s", "ş": "s",
    "Ö": "o", "ö": "o",
    "Ç": "c", "ç": "c",
})

def normalize_text(text: str) -> str:
    return " ".join(text.translate(TR_MAP).lower().strip().split())

# (barcode, name_tr, name_en, brand, kcal_100g, protein_100g, carbs_100g, fat_100g,
#  serving_label_tr, serving_label_en, serving_grams, unit_grams)
CATALOG_ITEMS = [
    # --- Yumurta & Kahvaltılık ---
    (None, "Haşlanmış Yumurta", "Boiled Egg", "", 143, 12.6, 0.7, 9.5, "1 Adet (55 g)", "1 Egg (55 g)", 55.0, 55.0),
    (None, "Yumurta (Bütün)", "Whole Egg", "", 143, 12.6, 0.7, 9.5, "1 Adet (55 g)", "1 Egg (55 g)", 55.0, 55.0),
    (None, "Sahanda Yumurta", "Fried Egg", "", 196, 13.6, 0.8, 15.0, "1 Adet (60 g)", "1 Egg (60 g)", 60.0, 60.0),
    (None, "Sade Omlet", "Plain Omelette", "", 154, 10.6, 0.8, 11.7, "1 Porsiyon (120 g)", "1 Serving (120 g)", 120.0, 120.0),
    (None, "Menemen", "Menemen (Turkish Scrambled Eggs)", "", 112, 6.2, 4.5, 7.8, "1 Porsiyon (200 g)", "1 Serving (200 g)", 200.0, 200.0),
    (None, "Beyaz Peynir", "White Feta Cheese", "", 264, 17.4, 1.5, 21.0, "1 Dilim (30 g)", "1 Slice (30 g)", 30.0, 30.0),
    (None, "Kaşar Peyniri", "Kashar Cheese", "", 353, 25.0, 1.4, 27.0, "1 Dilim (30 g)", "1 Slice (30 g)", 30.0, 30.0),
    (None, "Lor Peyniri", "Turkish Curd Cheese (Lor)", "", 98, 13.5, 3.6, 3.2, "2 Yemek Kaşığı (50 g)", "2 Tbsp (50 g)", 50.0, 25.0),
    (None, "Labne Peynir", "Labneh Cream Cheese", "", 198, 6.0, 4.0, 18.0, "1 Yemek Kaşığı (20 g)", "1 Tbsp (20 g)", 20.0, 20.0),
    (None, "Siyah Zeytin", "Black Olives", "", 145, 1.0, 3.8, 15.0, "10 Adet (40 g)", "10 Olives (40 g)", 40.0, 4.0),
    (None, "Yeşil Zeytin", "Green Olives", "", 132, 1.1, 3.5, 13.5, "10 Adet (40 g)", "10 Olives (40 g)", 40.0, 4.0),
    (None, "Tereyağı", "Butter", "", 717, 0.9, 0.1, 81.0, "1 Tatlı Kaşığı (10 g)", "1 Tsp (10 g)", 10.0, 10.0),
    (None, "Süzme Çiçek Balı", "Honey", "", 304, 0.3, 82.4, 0.0, "1 Yemek Kaşığı (20 g)", "1 Tbsp (20 g)", 20.0, 20.0),
    (None, "Tahin", "Tahini (Sesame Paste)", "", 595, 17.0, 21.0, 53.0, "1 Yemek Kaşığı (15 g)", "1 Tbsp (15 g)", 15.0, 15.0),
    (None, "Üzüm Pekmezi", "Grape Molasses (Pekmez)", "", 293, 0.5, 72.0, 0.1, "1 Yemek Kaşığı (20 g)", "1 Tbsp (20 g)", 20.0, 20.0),
    (None, "Fıstık Ezmesi (Şekersiz)", "Unsweetened Peanut Butter", "", 588, 25.0, 20.0, 50.0, "1 Yemek Kaşığı (15 g)", "1 Tbsp (15 g)", 15.0, 15.0),

    # --- Ekmek & Hamur İşi ---
    (None, "Tam Buğday Ekmeği", "Whole Wheat Bread", "", 247, 10.5, 43.0, 3.2, "1 Dilim (30 g)", "1 Slice (30 g)", 30.0, 30.0),
    (None, "Beyaz Ekmek", "White Bread", "", 255, 9.0, 49.0, 2.5, "1 Dilim (30 g)", "1 Slice (30 g)", 30.0, 30.0),
    (None, "Ekşi Mayalı Ekmek", "Sourdough Bread", "", 252, 9.5, 48.0, 1.8, "1 Dilim (40 g)", "1 Slice (40 g)", 40.0, 40.0),
    (None, "Çavdar Ekmeği", "Rye Bread", "", 242, 8.5, 46.0, 2.2, "1 Dilim (30 g)", "1 Slice (30 g)", 30.0, 30.0),
    (None, "Lavaş Ekmeği", "Lavash Flatbread", "", 275, 8.8, 54.0, 2.0, "1 Adet (60 g)", "1 Piece (60 g)", 60.0, 60.0),
    (None, "Susamlı Simit", "Turkish Sesame Simit", "", 310, 9.8, 56.0, 5.2, "1 Adet (100 g)", "1 Simit (100 g)", 100.0, 100.0),
    (None, "Peynirli Poğaça", "Turkish Cheese Pastry (Pogaca)", "", 345, 8.5, 39.0, 17.0, "1 Adet (80 g)", "1 Piece (80 g)", 80.0, 80.0),
    (None, "Sade Açma", "Turkish Soft Bagel (Acma)", "", 365, 7.8, 44.0, 17.5, "1 Adet (90 g)", "1 Piece (90 g)", 90.0, 90.0),
    (None, "Kaşarlı Tost", "Grilled Kashar Cheese Toast", "", 315, 14.5, 34.0, 13.0, "1 Adet (130 g)", "1 Toast (130 g)", 130.0, 130.0),
    ("2000000025175", "Yulaf Ezmesi", "Rolled Oats", "Jestra", 379, 13.2, 67.7, 6.5, "1 Porsiyon (40 g)", "1 Serving (40 g)", 40.0, 40.0),

    # --- Et, Tavuk, Balık ---
    (None, "Tavuk Göğsü (Izgara / Haşlama)", "Chicken Breast (Grilled / Boiled)", "", 165, 31.0, 0.0, 3.6, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Tavuk Göğsü (Çiğ)", "Chicken Breast (Raw)", "", 120, 22.5, 0.0, 2.6, "100 g", "100 g", 100.0, 100.0),
    (None, "Tavuk But (Derisiz Izgara)", "Chicken Thigh (Skinless Grilled)", "", 195, 26.0, 0.0, 9.5, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Izgara Köfte", "Grilled Turkish Meatballs (Kofte)", "", 235, 19.5, 6.0, 14.5, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 30.0),
    (None, "Dana Biftek / Antrikot (Izgara)", "Grilled Beef Steak", "", 245, 26.5, 0.0, 15.0, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Dana Kıyma (Orta Yağlı Pişmiş)", "Cooked Ground Beef", "", 254, 25.5, 0.0, 16.5, "100 g", "100 g", 100.0, 100.0),
    (None, "Izgara Somon", "Grilled Salmon", "", 208, 20.4, 0.0, 13.4, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Ton Balığı (Süzülmüş)", "Canned Tuna (Drained)", "", 132, 28.0, 0.0, 1.5, "1 Kutu (80 g)", "1 Can (80 g)", 80.0, 80.0),

    # --- Ev Yemekleri & Bakliyat ---
    (None, "Etli Kuru Fasulye", "Turkish White Bean Stew with Beef", "", 138, 8.2, 14.5, 5.2, "1 Tabak (250 g)", "1 Plate (250 g)", 250.0, 250.0),
    (None, "Zeytinyağlı Kuru Fasulye", "White Bean Stew in Olive Oil", "", 124, 6.8, 16.0, 3.6, "1 Tabak (250 g)", "1 Plate (250 g)", 250.0, 250.0),
    (None, "Nohut Yemeği", "Turkish Chickpea Stew", "", 142, 7.1, 18.5, 4.3, "1 Tabak (250 g)", "1 Plate (250 g)", 250.0, 250.0),
    (None, "Yeşil Mercimek Yemeği", "Green Lentil Stew", "", 118, 7.5, 16.2, 2.6, "1 Tabak (250 g)", "1 Plate (250 g)", 250.0, 250.0),
    (None, "Kıymalı Ispanak Yemeği", "Spinach Stew with Ground Beef", "", 88, 6.4, 4.8, 4.9, "1 Tabak (250 g)", "1 Plate (250 g)", 250.0, 250.0),
    (None, "Zeytinyağlı Taze Fasulye", "Green Beans in Olive Oil", "", 64, 1.8, 6.5, 3.5, "1 Tabak (200 g)", "1 Plate (200 g)", 200.0, 200.0),
    (None, "Karnıyarık", "Stuffed Eggplant with Beef (Karniyarik)", "", 156, 7.8, 6.5, 11.0, "1 Adet (220 g)", "1 Piece (220 g)", 220.0, 220.0),
    (None, "Yoğurtlu Mantı", "Turkish Dumplings with Yogurt (Manti)", "", 218, 9.2, 29.0, 7.2, "1 Tabak (250 g)", "1 Plate (250 g)", 250.0, 250.0),
    (None, "Cacık", "Turkish Yogurt & Cucumber Dip (Cacik)", "", 48, 2.6, 3.6, 2.5, "1 Kase (200 g)", "1 Bowl (200 g)", 200.0, 200.0),
    (None, "Mevsim Salata (Yağsız)", "Seasonal Green Salad", "", 28, 1.1, 4.5, 0.6, "1 Kase (150 g)", "1 Bowl (150 g)", 150.0, 150.0),

    # --- Pilav, Makarna & Çorbalar ---
    (None, "Pirinç Pilavı (Tereyağlı Pişmiş)", "Cooked Turkish Rice Pilaf", "", 148, 2.6, 27.5, 3.1, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Bulgur Pilavı (Pişmiş)", "Cooked Bulgur Pilaf", "", 115, 3.5, 21.0, 1.8, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Haşlanmış Makarna", "Cooked Pasta", "", 131, 5.0, 25.0, 1.1, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Haşlanmış Patates", "Boiled Potato", "", 87, 1.9, 20.1, 0.1, "1 Orta Boy (150 g)", "1 Medium (150 g)", 150.0, 150.0),
    (None, "Patates Kızartması", "French Fries", "", 312, 3.4, 41.0, 15.0, "1 Porsiyon (120 g)", "1 Serving (120 g)", 120.0, 120.0),
    (None, "Mercimek Çorbası", "Red Lentil Soup", "", 68, 4.2, 10.5, 1.2, "1 Kase (250 ml)", "1 Bowl (250 ml)", 250.0, 150.0),
    (None, "Ezogelin Çorbası", "Ezogelin Lentil & Bulgur Soup", "", 72, 3.8, 11.2, 1.5, "1 Kase (250 ml)", "1 Bowl (250 ml)", 250.0, 150.0),
    (None, "Domates Çorbası", "Tomato Soup", "", 58, 1.6, 8.8, 1.8, "1 Kase (250 ml)", "1 Bowl (250 ml)", 250.0, 150.0),
    (None, "Tarhana Çorbası", "Turkish Tarhana Soup", "", 76, 3.2, 12.0, 1.8, "1 Kase (250 ml)", "1 Bowl (250 ml)", 250.0, 150.0),
    (None, "Yayla Çorbası", "Turkish Yogurt & Mint Soup", "", 64, 2.8, 8.2, 2.2, "1 Kase (250 ml)", "1 Bowl (250 ml)", 250.0, 150.0),

    # --- Süt Ürünleri & İçecekler ---
    (None, "Yarım Yağlı Süt", "Semi-Skimmed Milk", "", 47, 3.3, 4.8, 1.6, "1 Su Bardağı (200 ml)", "1 Glass (200 ml)", 200.0, 200.0),
    (None, "Tam Yağlı Süt", "Whole Milk", "", 61, 3.2, 4.8, 3.3, "1 Su Bardağı (200 ml)", "1 Glass (200 ml)", 200.0, 200.0),
    (None, "Ev / Kase Yoğurt", "Plain Yogurt", "", 61, 3.5, 4.7, 3.3, "1 Kase (200 g)", "1 Bowl (200 g)", 200.0, 200.0),
    (None, "Süzme Yoğurt", "Strained Greek Yogurt", "", 98, 8.5, 4.2, 5.0, "1 Kase (150 g)", "1 Bowl (150 g)", 150.0, 150.0),
    (None, "Ayran", "Ayran Yogurt Drink", "", 38, 2.0, 2.8, 2.0, "1 Bardak (200 ml)", "1 Glass (200 ml)", 200.0, 200.0),
    (None, "Sade Kefir", "Plain Kefir", "", 52, 3.3, 4.5, 2.2, "1 Su Bardağı (200 ml)", "1 Glass (200 ml)", 200.0, 200.0),
    (None, "Şekersiz Sade Kahve / Americano", "Black Coffee (Unsweetened)", "", 2, 0.1, 0.0, 0.0, "1 Fincan (200 ml)", "1 Cup (200 ml)", 200.0, 200.0),
    (None, "Türk Kahvesi (Şekersiz)", "Turkish Coffee (Unsweetened)", "", 7, 0.3, 1.0, 0.2, "1 Fincan (70 ml)", "1 Cup (70 ml)", 70.0, 70.0),
    (None, "Sütlü Latte (Şekersiz)", "Caffe Latte (Unsweetened)", "", 42, 2.6, 3.8, 1.6, "1 Kupa (250 ml)", "1 Mug (250 ml)", 250.0, 250.0),
    (None, "Şekersiz Çay", "Unsweetened Black Tea", "", 1, 0.0, 0.2, 0.0, "1 Çay Bardağı (100 ml)", "1 Tea Glass (100 ml)", 100.0, 100.0),
    (None, "Taze Portakal Suyu", "Fresh Orange Juice", "", 45, 0.7, 10.4, 0.2, "1 Su Bardağı (200 ml)", "1 Glass (200 ml)", 200.0, 200.0),

    # --- Meyve, Kuruyemiş & Yağ ---
    (None, "Muz", "Banana", "", 89, 1.1, 22.8, 0.3, "1 Orta Boy (120 g)", "1 Medium (120 g)", 120.0, 120.0),
    (None, "Elma", "Apple", "", 52, 0.3, 13.8, 0.2, "1 Orta Boy (150 g)", "1 Medium (150 g)", 150.0, 150.0),
    (None, "Portakal", "Orange", "", 47, 0.9, 11.8, 0.1, "1 Orta Boy (150 g)", "1 Medium (150 g)", 150.0, 150.0),
    (None, "Mandalina", "Mandarin", "", 53, 0.8, 13.3, 0.3, "1 Adet (80 g)", "1 Piece (80 g)", 80.0, 80.0),
    (None, "Çilek", "Strawberries", "", 32, 0.7, 7.7, 0.3, "1 Kase (150 g)", "1 Bowl (150 g)", 150.0, 15.0),
    (None, "Karpuz", "Watermelon", "", 30, 0.6, 7.6, 0.2, "1 Dilim (200 g)", "1 Slice (200 g)", 200.0, 200.0),
    (None, "Çiğ Badem", "Raw Almonds", "", 579, 21.2, 21.6, 49.9, "1 Avuç (25 g)", "1 Handful (25 g)", 25.0, 1.2),
    (None, "Ceviz İçi", "Walnuts", "", 654, 15.2, 13.7, 65.2, "1 Avuç (25 g)", "1 Handful (25 g)", 25.0, 5.0),
    (None, "Çiğ Fındık", "Hazelnuts", "", 628, 15.0, 16.7, 60.8, "1 Avuç (25 g)", "1 Handful (25 g)", 25.0, 1.5),
    (None, "Medine Hurması", "Medjool Dates", "", 277, 1.8, 75.0, 0.2, "1 Adet (20 g)", "1 Date (20 g)", 20.0, 20.0),
    (None, "Zeytinyağı", "Olive Oil", "", 884, 0.0, 0.0, 100.0, "1 Yemek Kaşığı (13 g)", "1 Tbsp (13 g)", 13.0, 13.0),

    # --- Dışarıda / Hızlı Yemek ---
    (None, "Lahmacun", "Turkish Lahmacun", "", 215, 9.5, 28.0, 7.0, "1 Adet (130 g)", "1 Piece (130 g)", 130.0, 130.0),
    (None, "Kıymalı Pide", "Turkish Minced Meat Pide", "", 255, 11.5, 31.0, 9.2, "1 Porsiyon (250 g)", "1 Serving (250 g)", 250.0, 250.0),
    (None, "Tavuk Döner Dürüm", "Chicken Doner Wrap", "", 228, 14.5, 24.0, 8.2, "1 Adet (250 g)", "1 Wrap (250 g)", 250.0, 250.0),
    (None, "Et Döner (Porsiyon)", "Beef Doner Kebab", "", 265, 21.0, 4.5, 18.0, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 150.0),
    (None, "Çiğ Köfte (Etsiz)", "Turkish Cig Kofte", "", 185, 4.8, 32.0, 4.2, "1 Porsiyon (150 g)", "1 Serving (150 g)", 150.0, 30.0),

    # --- Yaygın Türkiye Market Barkodları ---
    ("8690526014111", "Eti Cin Portakallı", "Eti Cin Orange Jaffa Biscuit", "Eti", 412, 4.8, 72.0, 11.2, "1 Paket (25 g)", "1 Pack (25 g)", 25.0, 25.0),
    ("8690526068107", "Eti Form Kepekli Bisküvi", "Eti Form Whole Bran Biscuit", "Eti", 398, 9.5, 68.0, 8.2, "1 Paket (45 g)", "1 Pack (45 g)", 45.0, 9.0),
    ("8690526012018", "Eti Burçak Tam Buğdaylı Bisküvi", "Eti Burcak Whole Wheat Biscuit", "Eti", 456, 7.6, 65.4, 17.5, "1 Paket (131 g)", "1 Pack (131 g)", 131.0, 11.0),
    ("8690526095103", "Eti Lifalif Yulaf Ezmesi", "Eti Lifalif Rolled Oats", "Eti", 370, 12.6, 60.7, 7.0, "1 Porsiyon (40 g)", "1 Serving (40 g)", 40.0, 40.0),
    ("8690504019503", "Ülker Çikolatalı Gofret", "Ulker Chocolate Wafer", "Ülker", 522, 5.8, 58.0, 29.0, "1 Adet (36 g)", "1 Bar (36 g)", 36.0, 36.0),
    ("8690504065104", "Ülker Probis Proteinli Bisküvi", "Ulker Probis Protein Biscuit", "Ülker", 468, 12.0, 61.0, 19.0, "1 Paket (28 g)", "1 Pack (28 g)", 28.0, 28.0),
    ("8690504031208", "Ülker Bitter Çikolata %60", "Ulker 60% Dark Chocolate", "Ülker", 545, 7.2, 44.0, 36.0, "1 Kare (10 g)", "1 Square (10 g)", 60.0, 10.0),
    ("8690632005514", "Pınar Yarım Yağlı Süt", "Pinar Semi-Skimmed Milk", "Pınar", 47, 3.2, 4.8, 1.5, "1 Su Bardağı (200 ml)", "1 Cup (200 ml)", 200.0, 200.0),
    ("8690632042107", "Pınar Protein Süt Kakaolu", "Pinar High Protein Chocolate Milk", "Pınar", 64, 6.0, 7.5, 1.0, "1 Kutu (330 ml)", "1 Carton (330 ml)", 330.0, 330.0),
    ("8690572011102", "Sütaş Ayran", "Sutas Ayran Yogurt Drink", "Sütaş", 38, 2.0, 2.8, 2.0, "1 Bardak (200 ml)", "1 Glass (200 ml)", 200.0, 200.0),
    ("8690572034101", "Sütaş Süzme Peynir", "Sutas Strained White Cheese", "Sütaş", 232, 13.5, 3.8, 18.0, "1 Dilim (30 g)", "1 Slice (30 g)", 30.0, 30.0),
    ("8690572021101", "Sütaş Kaymaksız Yoğurt", "Sutas Plain Yogurt", "Sütaş", 62, 3.8, 4.6, 3.2, "1 Kase (200 g)", "1 Bowl (200 g)", 200.0, 200.0),
    ("8690767110114", "Sek Quark Sade", "Sek Plain Quark", "Sek", 78, 8.8, 4.5, 2.5, "1 Kase (140 g)", "1 Cup (140 g)", 140.0, 140.0),
    ("8690767210104", "Sek Protein Süt Çilekli", "Sek High Protein Strawberry Milk", "Sek", 62, 6.1, 7.2, 0.9, "1 Kutu (330 ml)", "1 Carton (330 ml)", 330.0, 330.0),
    ("8690565001105", "Dardanel Ton Balığı (Zeytinyağlı)", "Dardanel Tuna in Olive Oil", "Dardanel", 198, 24.0, 0.0, 11.0, "1 Kutu (80 g)", "1 Can (80 g)", 80.0, 80.0),
    ("8690565003109", "Dardanel Ton Balığı (Light)", "Dardanel Light Tuna", "Dardanel", 116, 25.5, 0.0, 1.0, "1 Kutu (80 g)", "1 Can (80 g)", 80.0, 80.0),
    ("8690624201108", "Nestlé Nesfit Tam Tahıllı Gevrek", "Nestle Nesfit Whole Grain Cereal", "Nestlé", 376, 8.5, 76.0, 2.8, "1 Porsiyon (30 g)", "1 Serving (30 g)", 30.0, 30.0),
    ("8690120060109", "Beypazarı Doğal Maden Suyu", "Beypazari Natural Mineral Water", "Beypazarı", 0, 0.0, 0.0, 0.0, "1 Şişe (200 ml)", "1 Bottle (200 ml)", 200.0, 200.0),
    ("5449000131805", "Coca-Cola Zero Sugar", "Coca-Cola Zero Sugar", "Coca-Cola", 0, 0.0, 0.0, 0.0, "1 Kutu (330 ml)", "1 Can (330 ml)", 330.0, 330.0),
]

def main():
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    if os.path.exists(DB_PATH):
        os.remove(DB_PATH)

    conn = sqlite3.connect(DB_PATH)
    cur = conn.cursor()
    cur.executescript("""
        CREATE TABLE foods (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            barcode TEXT,
            name_tr TEXT NOT NULL,
            name_en TEXT NOT NULL,
            normalized_tr TEXT NOT NULL,
            normalized_en TEXT NOT NULL,
            brand TEXT DEFAULT '',
            kcal_per_100g INTEGER NOT NULL,
            protein_per_100g REAL NOT NULL,
            carbs_per_100g REAL NOT NULL,
            fat_per_100g REAL NOT NULL,
            serving_label_tr TEXT DEFAULT '100 g',
            serving_label_en TEXT DEFAULT '100 g',
            serving_grams REAL DEFAULT 100.0,
            unit_grams REAL DEFAULT 100.0
        );
        CREATE INDEX idx_foods_barcode ON foods(barcode);
        CREATE INDEX idx_foods_norm_tr ON foods(normalized_tr);
        CREATE INDEX idx_foods_norm_en ON foods(normalized_en);
    """)

    rows = []
    for b, n_tr, n_en, br, kcal, p, c, f, s_tr, s_en, sg, ug in CATALOG_ITEMS:
        norm_tr = normalize_text(f"{br} {n_tr}".strip())
        norm_en = normalize_text(f"{br} {n_en}".strip())
        rows.append((b, n_tr, n_en, norm_tr, norm_en, br, kcal, p, c, f, s_tr, s_en, sg, ug))

    cur.executemany("""
        INSERT INTO foods (
            barcode, name_tr, name_en, normalized_tr, normalized_en, brand,
            kcal_per_100g, protein_per_100g, carbs_per_100g, fat_per_100g,
            serving_label_tr, serving_label_en, serving_grams, unit_grams
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    """, rows)

    conn.commit()
    count = cur.execute("SELECT COUNT(*) FROM foods").fetchone()[0]
    conn.close()
    print(f"OK: {DB_PATH} ({count} urun)")

if __name__ == "__main__":
    main()