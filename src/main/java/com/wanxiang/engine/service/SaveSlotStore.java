package com.wanxiang.engine.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** 存档槽文件存储端口：槽目录、slot.json 元信息与 zip 导入导出。 */
public interface SaveSlotStore {

    int CURRENT_FORMAT_VERSION = 1;

    boolean exists(Path path);

    boolean isDirectory(Path path);

    boolean isRegularFile(Path path);

    List<Path> listDirectories(Path root) throws Exception;

    void createDirectories(Path path) throws Exception;

    void move(Path source, Path target) throws Exception;

    void deleteTree(Path path);

    Map<String, Object> readSlotMeta(Path dir, String slotId);

    void writeSlotMeta(Path dir, Map<String, Object> meta) throws Exception;

    Map<String, Object> readBundleMeta(Path dir);

    byte[] exportZip(Path dir) throws Exception;

    void extractImportZip(byte[] bytes, Path target) throws Exception;
}
