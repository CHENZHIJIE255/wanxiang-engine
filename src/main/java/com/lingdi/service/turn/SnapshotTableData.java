package com.lingdi.service.turn;

import com.lingdi.entity.Actor;
import com.lingdi.entity.Arc;
import com.lingdi.entity.ArcClue;
import com.lingdi.entity.Attitude;
import com.lingdi.entity.Belief;
import com.lingdi.entity.Event;
import com.lingdi.entity.EventActor;
import com.lingdi.entity.Memory;
import com.lingdi.entity.SaveState;
import com.lingdi.entity.ThreadItem;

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
