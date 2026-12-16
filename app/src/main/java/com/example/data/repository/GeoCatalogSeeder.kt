package com.example.data.repository

import com.example.data.local.entity.GeoCatalogItemEntity

object GeoCatalogSeeder {
    fun defaultItems(): List<GeoCatalogItemEntity> = listOf(
        GeoCatalogItemEntity(category = "IGNEOUS", nameFa = "گرانیت", nameEn = "Granite", colorHex = 0xFFE57373, hatchPattern = "CROSSES", symbolCode = "Gr", description = "سنگ آذرین درونی اسیدی با بافت دانه‌ای"),
        GeoCatalogItemEntity(category = "IGNEOUS", nameFa = "بازالت", nameEn = "Basalt", colorHex = 0xFF455A64, hatchPattern = "CROSSES", symbolCode = "Bs", description = "سنگ آذرین بیرونی مافیک تیره"),
        GeoCatalogItemEntity(category = "IGNEOUS", nameFa = "آندزیت", nameEn = "Andesite", colorHex = 0xFF78909C, hatchPattern = "CROSSES", symbolCode = "An", description = "سنگ آذرین بیرونی حدواسط، میزبان رایج مس پورفیری"),
        GeoCatalogItemEntity(category = "IGNEOUS", nameFa = "دیوریت", nameEn = "Diorite", colorHex = 0xFF8D6E63, hatchPattern = "CROSSES", symbolCode = "Di", description = "سنگ آذرین درونی حدواسط"),
        GeoCatalogItemEntity(category = "IGNEOUS", nameFa = "گابرو", nameEn = "Gabbro", colorHex = 0xFF263238, hatchPattern = "CROSSES", symbolCode = "Gb", description = "سنگ آذرین درونی مافیک"),
        GeoCatalogItemEntity(category = "IGNEOUS", nameFa = "ریولیت", nameEn = "Rhyolite", colorHex = 0xFFF48FB1, hatchPattern = "CROSSES", symbolCode = "Ry", description = "معادل آتشفشانی گرانیت"),

        GeoCatalogItemEntity(category = "SEDIMENTARY", nameFa = "سنگ آهک", nameEn = "Limestone", colorHex = 0xFF64B5F6, hatchPattern = "BRICK", symbolCode = "Ls", description = "سنگ کربناته متشکل از کلسیت"),
        GeoCatalogItemEntity(category = "SEDIMENTARY", nameFa = "ماسه سنگ", nameEn = "Sandstone", colorHex = 0xFFFFD54F, hatchPattern = "DOTS", symbolCode = "Ss", description = "سنگ آواری با دانه‌های کوارتز"),
        GeoCatalogItemEntity(category = "SEDIMENTARY", nameFa = "شیل", nameEn = "Shale", colorHex = 0xFFA1887F, hatchPattern = "HORIZONTAL", symbolCode = "Sh", description = "سنگ رسی ورقه‌ورقه با دانه‌بندی ریز"),
        GeoCatalogItemEntity(category = "SEDIMENTARY", nameFa = "کنگلومرا", nameEn = "Conglomerate", colorHex = 0xFFFFB74D, hatchPattern = "DOTS", symbolCode = "Cg", description = "سنگ آواری درشت‌دانه با قلوه‌های گرد"),
        GeoCatalogItemEntity(category = "SEDIMENTARY", nameFa = "دولومیت", nameEn = "Dolomite", colorHex = 0xFF4DD0E1, hatchPattern = "BRICK", symbolCode = "Do", description = "سنگ کربناته غنی از منیزیم"),
        GeoCatalogItemEntity(category = "SEDIMENTARY", nameFa = "مارن", nameEn = "Marl", colorHex = 0xFFAED581, hatchPattern = "HORIZONTAL", symbolCode = "Mr", description = "سنگ آهکی رسی"),

        GeoCatalogItemEntity(category = "METAMORPHIC", nameFa = "مرمر", nameEn = "Marble", colorHex = 0xFFE1BEE7, hatchPattern = "DIAGONAL", symbolCode = "Mb", description = "سنگ آهک دگرگون شده"),
        GeoCatalogItemEntity(category = "METAMORPHIC", nameFa = "شیست", nameEn = "Schist", colorHex = 0xFF9575CD, hatchPattern = "DIAGONAL", symbolCode = "Sc", description = "سنگ دگرگونی دارای برگوارگی مشخص"),
        GeoCatalogItemEntity(category = "METAMORPHIC", nameFa = "گنیس", nameEn = "Gneiss", colorHex = 0xFF7986CB, hatchPattern = "DIAGONAL", symbolCode = "Gn", description = "دگرگونی درجه بالا با نوارهای روشن و تیره"),
        GeoCatalogItemEntity(category = "METAMORPHIC", nameFa = "کوارتزیت", nameEn = "Quartzite", colorHex = 0xFFFFE082, hatchPattern = "DIAGONAL", symbolCode = "Qz", description = "ماسه سنگ دگرگون شده بسیار سخت"),
        GeoCatalogItemEntity(category = "METAMORPHIC", nameFa = "اسلیت", nameEn = "Slate", colorHex = 0xFF607D8B, hatchPattern = "HORIZONTAL", symbolCode = "Sl", description = "دگرگونی درجه پایین شیل"),

        GeoCatalogItemEntity(category = "MINERAL", nameFa = "کوارتز", nameEn = "Quartz", colorHex = 0xFFECEFF1, hatchPattern = "SOLID", symbolCode = "Qtz", description = "SiO2 - سختی 7 موس"),
        GeoCatalogItemEntity(category = "MINERAL", nameFa = "کالکوپیریت", nameEn = "Chalcopyrite", colorHex = 0xFFFFCA28, hatchPattern = "CROSS_HATCH", symbolCode = "Ccp", description = "CuFeS2 - کانی اصلی مس"),
        GeoCatalogItemEntity(category = "MINERAL", nameFa = "پیریت", nameEn = "Pyrite", colorHex = 0xFFD4E157, hatchPattern = "CROSS_HATCH", symbolCode = "Py", description = "FeS2 - سولفید آهن"),
        GeoCatalogItemEntity(category = "MINERAL", nameFa = "گالن", nameEn = "Galena", colorHex = 0xFF90A4AE, hatchPattern = "CROSS_HATCH", symbolCode = "Gn-m", description = "PbS - کانی سرب"),
        GeoCatalogItemEntity(category = "MINERAL", nameFa = "مالاکیت", nameEn = "Malachite", colorHex = 0xFF26A69A, hatchPattern = "CROSS_HATCH", symbolCode = "Mal", description = "کربنات مس اکسیدی سبز رنگ"),

        GeoCatalogItemEntity(category = "TEXTURE", nameFa = "پورفیری (Porphyritic)", nameEn = "Porphyritic", colorHex = 0xFFBCAAA4, hatchPattern = "CROSSES", symbolCode = "Tx-Pr", description = "درشت‌بلورها در خمیره ریزدانه"),
        GeoCatalogItemEntity(category = "TEXTURE", nameFa = "آفانیتیک (ریزدانه)", nameEn = "Aphanitic", colorHex = 0xFFB0BEC5, hatchPattern = "SOLID", symbolCode = "Tx-Ap", description = "سردشدن سریع در سطح زمین"),
        GeoCatalogItemEntity(category = "TEXTURE", nameFa = "فانریتیک (درشت‌دانه)", nameEn = "Phaneritic", colorHex = 0xFFFFCCBC, hatchPattern = "CROSSES", symbolCode = "Tx-Ph", description = "تبلور آهسته در اعماق"),
        GeoCatalogItemEntity(category = "TEXTURE", nameFa = "برگواره (Foliated)", nameEn = "Foliated", colorHex = 0xFFB39DDB, hatchPattern = "DIAGONAL", symbolCode = "Tx-Fl", description = "جهت‌یافتگی کانی‌ها در دگرگونی"),

        GeoCatalogItemEntity(category = "SYMBOL", nameFa = "شیب و امتداد (Strike & Dip)", nameEn = "Strike & Dip", colorHex = 0xFF212121, hatchPattern = "SOLID", symbolCode = "⊢", description = "نمایش جهت امتداد و زاویه شیب لایه"),
        GeoCatalogItemEntity(category = "SYMBOL", nameFa = "گسل عادی / معکوس", nameEn = "Fault", colorHex = 0xFFD32F2F, hatchPattern = "SOLID", symbolCode = "⚡", description = "سطح شکستگی همراه با جابه‌جایی"),
        GeoCatalogItemEntity(category = "SYMBOL", nameFa = "محور تاق‌دیس / ناودیس", nameEn = "Fold Axis", colorHex = 0xFF1565C0, hatchPattern = "SOLID", symbolCode = "⋈", description = "خط لولا در چین‌خوردگی طبقات")
    )
}
