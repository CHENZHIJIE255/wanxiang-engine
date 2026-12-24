package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.arc.ArcNode;

import java.util.List;
import java.util.Optional;

/** 支线、节点与线索持久化端口。 */
public interface ArcStore {

    Optional<Arc> findArcById(String id);

    List<Arc> findAllArcs();

    Arc saveArc(Arc arc);

    List<Arc> saveAllArcs(List<Arc> arcs);

    void deleteArc(Arc arc);

    void deleteAllArcs();

    Optional<ArcNode> findNodeById(String id);

    List<ArcNode> findNodesByArcIdOrderByOrdAsc(String arcId);

    List<ArcNode> findAllNodes();

    ArcNode saveNode(ArcNode node);

    void deleteNode(ArcNode node);

    long countNodes();

    void deleteAllNodes();

    Optional<ArcClue> findClueById(String id);

    List<ArcClue> findCluesByArcId(String arcId);

    List<ArcClue> findAllClues();

    ArcClue saveClue(ArcClue clue);

    List<ArcClue> saveAllClues(List<ArcClue> clues);

    void deleteClue(ArcClue clue);

    void deleteAllClues();
}
