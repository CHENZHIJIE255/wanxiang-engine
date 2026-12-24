package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Arc;
import com.wanxiang.engine.entity.ArcClue;
import com.wanxiang.engine.entity.ArcNode;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.repo.ArcRepo;
import com.wanxiang.engine.service.store.ArcStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** ArcStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaArcStore implements ArcStore {

    private final ArcRepo arcRepo;
    private final ArcNodeRepo arcNodeRepo;
    private final ArcClueRepo arcClueRepo;

    @Override
    public Optional<Arc> findArcById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return arcRepo.findById(id);
    }

    @Override
    public List<Arc> findAllArcs() {
        return arcRepo.findAll();
    }

    @Override
    public Arc saveArc(Arc arc) {
        return arcRepo.save(arc);
    }

    @Override
    public List<Arc> saveAllArcs(List<Arc> arcs) {
        return arcRepo.saveAll(arcs);
    }

    @Override
    public void deleteArc(Arc arc) {
        arcRepo.delete(arc);
    }

    @Override
    public void deleteAllArcs() {
        arcRepo.deleteAll();
    }

    @Override
    public Optional<ArcNode> findNodeById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return arcNodeRepo.findById(id);
    }

    @Override
    public List<ArcNode> findNodesByArcIdOrderByOrdAsc(String arcId) {
        if (arcId == null || arcId.isBlank()) return List.of();
        return arcNodeRepo.findByArcIdOrderByOrdAsc(arcId);
    }

    @Override
    public List<ArcNode> findAllNodes() {
        return arcNodeRepo.findAll();
    }

    @Override
    public ArcNode saveNode(ArcNode node) {
        return arcNodeRepo.save(node);
    }

    @Override
    public void deleteNode(ArcNode node) {
        arcNodeRepo.delete(node);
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
        return arcClueRepo.findById(id);
    }

    @Override
    public List<ArcClue> findCluesByArcId(String arcId) {
        if (arcId == null || arcId.isBlank()) return List.of();
        return arcClueRepo.findByArcId(arcId);
    }

    @Override
    public List<ArcClue> findAllClues() {
        return arcClueRepo.findAll();
    }

    @Override
    public ArcClue saveClue(ArcClue clue) {
        return arcClueRepo.save(clue);
    }

    @Override
    public List<ArcClue> saveAllClues(List<ArcClue> clues) {
        return arcClueRepo.saveAll(clues);
    }

    @Override
    public void deleteClue(ArcClue clue) {
        arcClueRepo.delete(clue);
    }

    @Override
    public void deleteAllClues() {
        arcClueRepo.deleteAll();
    }
}
