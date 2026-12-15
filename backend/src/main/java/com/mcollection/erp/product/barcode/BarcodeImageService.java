package com.mcollection.erp.product.barcode;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.oned.Code128Writer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.Map;

/** Renders printable barcode/QR images (PNG) with ZXing. */
@Service
public class BarcodeImageService {

    private static final int WIDTH = 420;
    private static final int CODE128_HEIGHT = 130;
    private static final int QR_SIZE = 380;

    public byte[] code128Png(String code) {
        try {
            BitMatrix matrix = new Code128Writer()
                    .encode(code, BarcodeFormat.CODE_128, WIDTH, CODE128_HEIGHT,
                            Map.of(EncodeHintType.MARGIN, 10));
            return toPng(matrix);
        } catch (Exception e) {
            throw new ApiExceptions.BadRequestException("Cannot render barcode: " + e.getMessage());
        }
    }

    public byte[] qrPng(String payload) {
        try {
            BitMatrix matrix = new QRCodeWriter()
                    .encode(payload, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE,
                            Map.of(EncodeHintType.MARGIN, 4));
            return toPng(matrix);
        } catch (Exception e) {
            throw new ApiExceptions.BadRequestException("Cannot render QR code: " + e.getMessage());
        }
    }

    private static byte[] toPng(BitMatrix matrix) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(matrix, "PNG", out);
        return out.toByteArray();
    }
}
