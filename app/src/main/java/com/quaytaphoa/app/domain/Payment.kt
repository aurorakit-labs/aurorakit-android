package com.quaytaphoa.app.domain

import java.text.Normalizer

/**
 * Thanh toán VietQR offline + mã đơn đối soát nhiều quầy (domain-v1 mục 19).
 * VietQR được sinh cục bộ theo EMVCo/NAPAS, không gọi API và không cần Internet.
 */

data class BankInfo(val bin: String, val shortName: String, val fullName: String) {
    val name: String get() = shortName
}

object VietQRBanks {
    val common: List<BankInfo> = listOf(
        BankInfo("970436", "Vietcombank", "Ngân hàng TMCP Ngoại thương Việt Nam"),
        BankInfo("970415", "VietinBank", "Ngân hàng TMCP Công thương Việt Nam"),
        BankInfo("970418", "BIDV", "Ngân hàng TMCP Đầu tư và Phát triển Việt Nam"),
        BankInfo("970405", "Agribank", "Ngân hàng Nông nghiệp và Phát triển Nông thôn Việt Nam"),
        BankInfo("970407", "Techcombank", "Ngân hàng TMCP Kỹ thương Việt Nam"),
        BankInfo("970422", "MB Bank", "Ngân hàng TMCP Quân đội"),
        BankInfo("970416", "ACB", "Ngân hàng TMCP Á Châu"),
        BankInfo("970432", "VPBank", "Ngân hàng TMCP Việt Nam Thịnh Vượng"),
        BankInfo("970423", "TPBank", "Ngân hàng TMCP Tiên Phong"),
        BankInfo("970403", "Sacombank", "Ngân hàng TMCP Sài Gòn Thương Tín"),
        BankInfo("970437", "HDBank", "Ngân hàng TMCP Phát triển TP.HCM"),
        BankInfo("970441", "VIB", "Ngân hàng TMCP Quốc tế Việt Nam"),
        BankInfo("970426", "MSB", "Ngân hàng TMCP Hàng hải Việt Nam"),
        BankInfo("970448", "OCB", "Ngân hàng TMCP Phương Đông"),
        BankInfo("970443", "SHB", "Ngân hàng TMCP Sài Gòn - Hà Nội"),
        BankInfo("970440", "SeABank", "Ngân hàng TMCP Đông Nam Á"),
        BankInfo("970431", "Eximbank", "Ngân hàng TMCP Xuất Nhập khẩu Việt Nam"),
        BankInfo("970449", "LPBank", "Ngân hàng TMCP Lộc Phát Việt Nam"),
        BankInfo("970425", "ABBank", "Ngân hàng TMCP An Bình"),
        BankInfo("970427", "VietABank", "Ngân hàng TMCP Việt Á"),
        BankInfo("970433", "VietBank", "Ngân hàng TMCP Việt Nam Thương Tín"),
        BankInfo("970438", "BaoViet Bank", "Ngân hàng TMCP Bảo Việt"),
        BankInfo("970428", "Nam A Bank", "Ngân hàng TMCP Nam Á"),
        BankInfo("970409", "Bac A Bank", "Ngân hàng TMCP Bắc Á"),
        BankInfo("970412", "PVcomBank", "Ngân hàng TMCP Đại Chúng Việt Nam"),
        BankInfo("970400", "SaigonBank", "Ngân hàng TMCP Sài Gòn Công Thương"),
        BankInfo("970419", "NCB", "Ngân hàng TMCP Quốc Dân"),
        BankInfo("970430", "PGBank", "Ngân hàng TMCP Xăng dầu Petrolimex"),
        BankInfo("970452", "KienlongBank", "Ngân hàng TMCP Kiên Long"),
        BankInfo("971025", "MoMo", "Công ty Cổ phần Dịch vụ Di động Trực tuyến"),
        BankInfo("963388", "Timo", "Ngân hàng số Timo by BVBank"),
        BankInfo("546034", "CAKE", "Ngân hàng số CAKE by VPBank"),
    )

    fun bank(bin: String): BankInfo? = common.firstOrNull { it.bin == bin }
}

/**
 * Tài khoản nhận VietQR của một cửa hàng. Đây là thông tin nhận tiền công khai để khách quét,
 * không phải mật khẩu/khóa ngân hàng. Chỉ chủ quầy sửa; nhân viên nhận bản đồng bộ qua LAN.
 */
data class PaymentAccountConfig(
    val shopId: String,
    val bankBin: String,
    val bankName: String,
    val accountNumber: String,
    val accountName: String,
    val enabled: Boolean = true,
    val updatedAtUtc: Long = System.currentTimeMillis(),
) {
    val normalized: PaymentAccountConfig
        get() = copy(
            bankBin = bankBin.filter { it.isDigit() },
            bankName = bankName.trim(),
            accountNumber = accountNumber.filter { it.isLetterOrDigit() },
            accountName = VietQR.normalizedAccountName(accountName),
        )

    val maskedAccountNumber: String
        get() {
            val value = normalized.accountNumber
            return if (value.length > 4) "••••" + value.takeLast(4) else value
        }

    val accountLast4: String get() = normalized.accountNumber.takeLast(4)

    fun validate(): DomainError? {
        val value = normalized
        if (value.bankBin.length != 6 || !value.bankBin.all { it.isDigit() }) return DomainError.PAYMENT_ACCOUNT_INVALID
        if (value.accountNumber.length !in 4..32) return DomainError.PAYMENT_ACCOUNT_INVALID
        if (value.accountName.isEmpty() || value.accountName.length > 50) return DomainError.PAYMENT_ACCOUNT_INVALID
        if (value.bankName.isEmpty()) return DomainError.PAYMENT_ACCOUNT_INVALID
        return null
    }
}

object VietQR {
    const val NAPAS_GUID = "A000000727"
    const val TRANSFER_TO_ACCOUNT_SERVICE = "QRIBFTTA"

    /** Sinh payload VietQR động (có số tiền + nội dung đối soát) hoàn toàn offline. */
    fun payload(config: PaymentAccountConfig, amountVnd: Long, content: String): DomainResult<String> {
        config.validate()?.let { return DomainResult.Err(it) }
        if (amountVnd <= 0) return DomainResult.Err(DomainError.PAYMENT_ACCOUNT_INVALID)
        val account = config.normalized
        val purpose = normalizedPurpose(content)
        val beneficiary = tlv("00", account.bankBin) + tlv("01", account.accountNumber)
        val merchantAccount = tlv("00", NAPAS_GUID) + tlv("01", beneficiary) + tlv("02", TRANSFER_TO_ACCOUNT_SERVICE)
        val sb = StringBuilder()
        sb.append(tlv("00", "01"))
        sb.append(tlv("01", "12"))
        sb.append(tlv("38", merchantAccount))
        sb.append(tlv("52", "0000"))
        sb.append(tlv("53", "704"))
        sb.append(tlv("54", amountVnd.toString()))
        sb.append(tlv("58", "VN"))
        sb.append(tlv("59", account.accountName))
        sb.append(tlv("60", "Vietnam"))
        if (purpose.isNotEmpty()) sb.append(tlv("62", tlv("08", purpose)))
        sb.append("6304")
        return DomainResult.Ok(sb.toString() + crc16CcittFalse(sb.toString()))
    }

    /** QR tĩnh để chủ quầy kiểm tra cấu hình (không có số tiền). */
    fun staticPayload(config: PaymentAccountConfig, content: String = "QUAY TAP HOA"): DomainResult<String> {
        config.validate()?.let { return DomainResult.Err(it) }
        val account = config.normalized
        val beneficiary = tlv("00", account.bankBin) + tlv("01", account.accountNumber)
        val merchantAccount = tlv("00", NAPAS_GUID) + tlv("01", beneficiary) + tlv("02", TRANSFER_TO_ACCOUNT_SERVICE)
        val sb = StringBuilder()
        sb.append(tlv("00", "01"))
        sb.append(tlv("01", "11"))
        sb.append(tlv("38", merchantAccount))
        sb.append(tlv("52", "0000"))
        sb.append(tlv("53", "704"))
        sb.append(tlv("58", "VN"))
        sb.append(tlv("59", account.accountName))
        sb.append(tlv("60", "Vietnam"))
        val purpose = normalizedPurpose(content)
        if (purpose.isNotEmpty()) sb.append(tlv("62", tlv("08", purpose)))
        sb.append("6304")
        return DomainResult.Ok(sb.toString() + crc16CcittFalse(sb.toString()))
    }

    fun tlv(id: String, value: String): String = id + value.length.toString().padStart(2, '0') + value

    fun crc16CcittFalse(text: String): String {
        var crc = 0xFFFF
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc.toString(16).uppercase().padStart(4, '0')
    }

    fun normalizedAccountName(value: String): String {
        val folded = stripDiacritics(value).uppercase()
        val cleaned = folded.map { ch ->
            when {
                ch == 'Đ' -> 'D'
                ch.isLetterOrDigit() || ch == ' ' -> ch
                else -> ' '
            }
        }.joinToString("")
        return cleaned.split(" ").filter { it.isNotEmpty() }.joinToString(" ").take(50).trim()
    }

    fun normalizedPurpose(value: String): String {
        val folded = stripDiacritics(value).uppercase()
        return folded.filter { it.isLetterOrDigit() || it == '-' || it == ' ' }.take(25).trim()
    }

    private fun stripDiacritics(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{Mn}+"), "").replace('đ', 'd').replace('Đ', 'D')
    }
}

/**
 * Mã đơn đối soát: HD-YYYYMMDD-Q##-####-CC.
 * Q## do máy chủ cấp (Q01 chủ quầy), #### là số thứ tự riêng của quầy trong ngày,
 * CC là hai số kiểm tra mod-97 để phát hiện gõ sai khi đối soát sao kê.
 */
object OrderCode {
    fun make(businessDate: String, counterCode: String, dailySequence: Long): String {
        val compactDate = businessDate.replace("-", "")
        val counter = normalizedCounterCode(counterCode)
        val sequence = maxOf(1L, dailySequence).toString().padStart(4, '0')
        val check = checkDigits(compactDate, counter, dailySequence)
        return "HD-$compactDate-$counter-$sequence-$check"
    }

    fun normalizedCounterCode(value: String): String {
        val number = value.filter { it.isDigit() }.toIntOrNull() ?: 1
        return "Q" + number.coerceIn(1, 99).toString().padStart(2, '0')
    }

    fun counterNumber(value: String): Int = value.filter { it.isDigit() }.toIntOrNull() ?: 0

    fun checkDigits(compactDate: String, counterCode: String, dailySequence: Long): String {
        val numeric = compactDate +
            counterNumber(counterCode).toString().padStart(2, '0') +
            maxOf(1L, dailySequence).toString().padStart(4, '0') + "00"
        var remainder = 0
        for (ch in numeric) {
            if (ch.isDigit()) remainder = (remainder * 10 + (ch - '0')) % 97
        }
        return (98 - remainder).toString().padStart(2, '0')
    }

    fun isValid(code: String): Boolean {
        val parts = code.split("-")
        if (parts.size != 5 || parts[0] != "HD" || parts[1].length != 8) return false
        val sequence = parts[3].toLongOrNull() ?: return false
        return checkDigits(parts[1], parts[2], sequence) == parts[4]
    }

    /** Dự phòng tạm thời cho thiết bị nhân viên chưa nhận mã quầy từ máy chủ. */
    fun fallbackCounterCode(deviceId: String): String {
        var hash = 0
        for (ch in deviceId) hash = (hash * 31 + ch.code) % 98
        return "Q" + (hash + 2).toString().padStart(2, '0')
    }
}

data class OrderReservation(
    val orderCode: String,
    val counterCode: String,
    val dailySequence: Long,
    val businessDate: String,
)

object CustomerInfoValidator {
    fun normalizedName(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.take(80)

    fun normalizedPhone(value: String?): DomainResult<String?> {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return DomainResult.Ok(null)
        val digits = trimmed.filter { it.isDigit() }
        val allowed = trimmed.all { it.isDigit() || it == '+' || it == ' ' || it == '.' || it == '-' }
        if (digits.length !in 8..15 || !allowed) return DomainResult.Err(DomainError.CUSTOMER_INFO_INVALID)
        return DomainResult.Ok(trimmed)
    }

    fun normalizedNote(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.take(160)
}
