package com.wanxiang.engine.service.scenario;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** 场景包文件存储端口：剧本目录查询、压缩包导入导出与 JSON 文件读取。 */
public interface ScenarioPackageStore {

    boolean exists(Path path);

    boolean isDirectory(Path path);

    boolean isRegularFile(Path path);

    boolean isScenarioDirectory(Path dir);

    List<Path> listDirectories(Path dir) throws Exception;

    void createDirectories(Path dir) throws Exception;

    void move(Path source, Path target) throws Exception;

    void deleteTree(Path path);

    byte[] zipDirectory(Path root) throws Exception;

    void extractZip(byte[] bytes, Path target) throws Exception;

    Path findScenarioRoot(Path temp) throws Exception;

    Map<String, Object> readJsonMap(Path file) throws Exception;
}
