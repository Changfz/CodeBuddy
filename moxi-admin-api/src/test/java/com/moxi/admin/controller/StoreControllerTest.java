package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.system.entity.SysStore;
import com.moxi.system.service.SysStoreService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StoreControllerTest {

    private final SysStoreService storeService = mock(SysStoreService.class);
    private final StoreController controller = new StoreController(storeService);

    @Test
    void getReportsWhetherQrConfigured() {
        SysStore s = new SysStore();
        s.setId(1L);
        s.setName("艾灸养生店");
        s.setPayQrPath("store-qr/pay-qr-1-1700000000000.png");
        when(storeService.findById(1L)).thenReturn(s);

        var res = controller.get(1L);

        assertEquals(0, res.getCode());
        assertEquals(Boolean.TRUE, res.getData().get("hasPayQr"));
        assertEquals("艾灸养生店", res.getData().get("name"));
    }

    @Test
    void getReportsMissingQr() {
        SysStore s = new SysStore();
        s.setId(1L);
        s.setName("艾灸养生店");
        when(storeService.findById(1L)).thenReturn(s);

        var res = controller.get(1L);

        assertEquals(Boolean.FALSE, res.getData().get("hasPayQr"));
        assertNull(res.getData().get("payQrVersion"));
    }

    /**
     * 门店不存在时不能返回 200 空壳：前端看到 hasPayQr=false 会当成
     * 「还没上传」，而不是「门店配错了」，排查方向就跑偏了。
     */
    @Test
    void getThrowsWhenStoreMissing() {
        when(storeService.findById(99L)).thenReturn(null);
        assertThrows(BusinessException.class, () -> controller.get(99L));
    }

    @Test
    void uploadDelegatesToService() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "qr.png", "image/png", "png-bytes".getBytes(StandardCharsets.UTF_8));
        SysStore s = new SysStore();
        s.setId(1L);
        s.setName("艾灸养生店");
        s.setPayQrPath("store-qr/pay-qr-1-1.png");
        when(storeService.savePayQr(1L, file)).thenReturn(s);

        var res = controller.uploadPayQr(1L, file);

        assertEquals(0, res.getCode());
        assertEquals(Boolean.TRUE, res.getData().get("hasPayQr"));
    }

    /**
     * 图片不存在时必须给 404，而不是 200 + 空 body——
     * 空 body 在 <img> 里表现为破图，看着像前端坏了。
     */
    @Test
    void imageReturns404WhenNotConfigured() {
        when(storeService.readPayQr(1L)).thenReturn(null);
        var res = controller.payQrImage(1L);
        assertEquals(404, res.getStatusCode().value());
    }

    @Test
    void imageReturnsBytesAndPngType() {
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G'};
        when(storeService.readPayQr(1L))
                .thenReturn(new SysStoreService.PayQrImage(png, "image/png"));

        var res = controller.payQrImage(1L);

        assertEquals(200, res.getStatusCode().value());
        assertArrayEquals(png, res.getBody());
        assertEquals("image/png", res.getHeaders().getContentType().toString());
    }

    /** 传 JPEG 时不能再标 image/png，否则 Safari 按 PNG 解码直接破图。 */
    @Test
    void imageKeepsJpegType() {
        byte[] jpg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        when(storeService.readPayQr(1L))
                .thenReturn(new SysStoreService.PayQrImage(jpg, "image/jpeg"));

        var res = controller.payQrImage(1L);

        assertEquals("image/jpeg", res.getHeaders().getContentType().toString());
    }
}
