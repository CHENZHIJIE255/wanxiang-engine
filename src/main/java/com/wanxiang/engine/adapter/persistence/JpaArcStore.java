package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.repo.ArcRepo;
import com.wanxiang.engine.service.store.ArcStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** ArcStore 的 JPA 适配器：领域支线/节点/线索与持久化实体隔离。 */
@Component
@RequiredArgsConstructor
public class JpaArcStore implements ArcStore {

    private final ArcRepo arcRepo;
    private final ArcNodeRepo arcNodeRepo;
    private final ArcClueRepo arcClueRepo;
    private final ArcMapper arcMapper;
    private final ArcNodeMapper arcNodeMapper;
    private final ArcClueMapper arcClueMapper;

    @Override
    public Optional<Arc> findArcById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return arcRepo.findById(id).map(arcMapper::toDomain);
    }

    @Override
    public List<Arc> findAllArcs() {
        return arcRepo.findAll().stream().map(arcMapper::toDomain).toList();
    }

    @Override
    public Arc saveArc(Arc arc) {
        return arcMapper.toDomain(arcRepo.save(arcMapper.toEntity(arc)));
    }

    @Override
    public List<Arc> saveAllArcs(List<Arc> arcs) {
        return arcRepo.saveAll(arcs.stream().map(arcMapper::toEntity).toList())
                .stream().map(arcMapper::toDomain).toList();
    }

    @Override
    public void deleteArc(Arc arc) {
        if (arc == null || arc.getId() == null) return;
        arcRepo.findById(arc.getId()).ifPresent(arcRepo::delete);
    }

    @Override
    public void deleteAllArcs() {
        arcRepo.deleteAll();
    }

    @Override
    public Optional<ArcNode> findNodeById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return arcNodeRepo.findById(id).map(arcNodeMapper::toDomain);
    }

    @Override
    public List<ArcNode> findNodesByArcIdOrderByOrdAsc(String arcId) {
        if (arcId == null || arcId.isBlank()) return List.of();
        return arcNodeRepo.findByArcIdOrderByOrdAsc(arcId).stream().map(arcNodeMapper::toDomain).toList();
    }

    @Override
    public List<ArcNode> findAllNodes() {
        return arcNodeRepo.findAll().stream().map(arcNodeMapper::toDomain).toList();
    }

    @Override
    public ArcNode saveNode(ArcNode node) {
        return arcNodeMapper.toDomain(arcNodeRepo.save(arcNodeMapper.toEntity(node)));
    }

    @Override
    public void deleteNode(ArcNode node) {
        if (node == null || node.getId() == null) return;
        arcNodeRepo.findById(node.getId()).ifPresent(arcNodeRepo::delete);
    }

    @Override
    public long countNodes() {
        return arcNodeRepo.count();
    }

    @Override
    public void deleteAllNodes() {
        arcNodeRepo.deleteAll();
    }

    @Override
    public Optional<ArcClue> findClueById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return arcClueRepo.findById(id).map(arcClueMapper::toDomain);
    }

    @Override
    public List<ArcClue> findCluesByArcId(String arcId) {
        if (arcId == null || arcId.isBlank()) return List.of();
        return arcClueRepo.findByArcId(arcId).stream().map(arcClueMapper::toDomain).toList();
    }

    @Override
    public List<ArcClue> findAllClues() {
        return arcClueRepo.findAll().stream().map(arcClueMapper::toDomain).toList();
    }

    @Override
    public ArcClue saveClue(ArcClue clue) {
        return arcClueMapper.toDomain(arcClueRepo.save(arcClueMapper.toEntity(clue)));
    }

    @Override
    public List<ArcClue> saveAllClues(List<ArcClue> clues) {
        return arcClueRepo.saveAll(clues.stream().map(arcClueMapper::toEntity).toList())
                .stream().map(arcClueMapper::toDomain).toList();
    }

    @Override
    public void deleteClue(ArcClue clue) {
        if (clue == null || clue.getId() == null) return;
        arcClueRepo.findById(clue.getId()).ifPresent(arcClueRepo::delete);
    }

    @Override
    public void deleteAllClues() {
        arcClueRepo.deleteAll();
    }
}
