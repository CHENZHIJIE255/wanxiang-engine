package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.thread.ThreadItem;

import java.util.List;

/** 快照/存档包中的运行时表数据集合；JSON 编解码由 TurnSnapshotCodec 统一负责。 */
record SnapshotTableData(List<SaveState> saveStates,
                         List<Actor> actors,
                         List<Event> events,
                         List<EventActor> eventActors,
                         List<Memory> memories,
                         List<Attitude> attitudes,
                         List<Belief> beliefs,
                         List<Arc> arcs,
                         List<ArcClue> arcClues,
                         List<ThreadItem> threads) {}
