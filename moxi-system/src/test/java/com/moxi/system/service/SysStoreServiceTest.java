package com.moxi.system.service;

import com.moxi.common.BusinessException;
import com.moxi.system.config.UploadProperties;
import com.moxi.system.entity.SysStore;
import com.moxi.system.mapper.SysStoreMapper;
import com.moxi.system.service.impl.SysStoreServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SysStoreServiceTest {

    @Mock
    private SysStoreMapper storeMapper;

    @TempDir
    Path tmp;

    private SysStoreServiceImpl service;

    @BeforeEach
    void setUp() {
        UploadProperties props = new UploadProperties();
        props.setDir(tmp.toString());
        service = spy(new SysStoreServiceImpl(props));
        lenient().doReturn(storeMapper).when(service).getBaseMapper();
    }

    private SysStore store(String qrPath) {
        SysStore s = new SysStore();
        s.setId(1L);
        s.setName("艾灸养生店");
        s.setPayQrPath(qrPath);
        return s;
    }

    private MockMultipartFile png(String name) {
        return new MockMultipartFile("file", name, "image/png",
                "fake-png".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void saveWritesFileAndStoresRelativePath() throws IOException {
        doReturn(store(null)).when(service).findById(1L);
        doReturn(true).when(service).update(any());

        SysStore saved = service.savePayQr(1L, png("qr.png"));

        assertNotNull(saved.getPayQrPath());
        assertTrue(saved.getPayQrPath().startsWith("store-qr/"));
        // 库里存相对路径，实际文件落在上传根目录下
        Path onDisk = tmp.resolve(saved.getPayQrPath());
        assertTrue(Files.exists(onDisk), "图片应写到 " + onDisk);
        assertEquals("fake-png", Files.readString(onDisk));
    }

    /**
     * 原始文件名不可信（可能带 ../ 或中文），落盘名必须自己生成。
     */
    @Test
    void saveIgnoresOriginalFileName() {
        doReturn(store(null)).when(service).findById(1L);
        doReturn(true).when(service).update(any());

        SysStore saved = service.savePayQr(1L, png("../../../etc/passwd.png"));

        assertFalse(saved.getPayQrPath().contains(".."));
        assertTrue(saved.getPayQrPath().matches("store-qr/pay-qr-1-\\d+\\.png"));
    }

    @Test
    void saveRejectsUnsupportedExtension() {
        doReturn(store(null)).when(service).findById(1L);
        // SVG 能带脚本，不收
        MockMultipartFile svg = new MockMultipartFile("file", "qr.svg", "image/svg+xml",
                "<svg/>".getBytes(StandardCharsets.UTF_8));
        assertThrows(BusinessException.class, () -> service.savePayQr(1L, svg));
    }

    @Test
    void saveRejectsEmptyFile() {
        doReturn(store(null)).when(service).findById(1L);
        MockMultipartFile empty = new MockMultipartFile("file", "qr.png", "image/png", new byte[0]);
        assertThrows(BusinessException.class, () -> service.savePayQr(1L, empty));
    }

    @Test
    void saveRejectsUnknownStore() {
        doReturn(null).when(service).findById(9L);
        assertThrows(BusinessException.class, () -> service.savePayQr(9L, png("qr.png")));
    }

    /**
     * 替换时旧图要删掉，否则备份目录会一直堆历史版本。
     */
    @Test
    void saveDeletesPreviousFile() throws IOException {
        Path old = tmp.resolve("store-qr/old.png");
        Files.createDirectories(old.getParent());
        Files.writeString(old, "old");
        doReturn(store("store-qr/old.png")).when(service).findById(1L);
        doReturn(true).when(service).update(any());

        service.savePayQr(1L, png("new.png"));

        assertFalse(Files.exists(old), "旧图应被删除");
    }

    @Test
    void clearRemovesPathAndFile() throws IOException {
        Path old = tmp.resolve("store-qr/old.png");
        Files.createDirectories(old.getParent());
        Files.writeString(old, "old");
        doReturn(store("store-qr/old.png")).when(service).findById(1L);
        doReturn(true).when(service).update(any());

        SysStore cleared = service.clearPayQr(1L);

        assertNull(cleared.getPayQrPath());
        assertFalse(Files.exists(old));
    }

    @Test
    void readReturnsNullWhenNotConfigured() {
        doReturn(store(null)).when(service).findById(1L);
        assertNull(service.readPayQr(1L));
    }

    @Test
    void readReturnsNullWhenFileMissing() {
        doReturn(store("store-qr/gone.png")).when(service).findById(1L);
        assertNull(service.readPayQr(1L));
    }

    @Test
    void readReturnsBytes() throws IOException {
        Path f = tmp.resolve("store-qr/ok.png");
        Files.createDirectories(f.getParent());
        Files.write(f, new byte[]{1, 2, 3});
        doReturn(store("store-qr/ok.png")).when(service).findById(1L);

        var image = service.readPayQr(1L);
        assertArrayEquals(new byte[]{1, 2, 3}, image.bytes());
        assertEquals("image/png", image.contentType());
    }

    /**
     * 库里若被写进越界路径，读的时候必须拒绝，不能把任意文件当图片吐出去。
     */
    @Test
    void readRefusesPathOutsideRoot() throws IOException {
        Path outside = tmp.getParent().resolve("secret.png");
        Files.write(outside, new byte[]{9});
        doReturn(store("../secret.png")).when(service).findById(1L);

        assertNull(service.readPayQr(1L));
    }

    @Test
    void onlyOneFileLeftAfterRepeatedUploads() throws IOException {
        doReturn(store(null)).when(service).findById(1L);
        doReturn(true).when(service).update(any());
        SysStore first = service.savePayQr(1L, png("a.png"));
        doReturn(store(first.getPayQrPath())).when(service).findById(1L);
        service.savePayQr(1L, png("b.png"));

        try (Stream<Path> files = Files.list(tmp.resolve("store-qr"))) {
            assertEquals(1, files.count(), "同一门店只应保留一张收款码");
        }
    }
}
