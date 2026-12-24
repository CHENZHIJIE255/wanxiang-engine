package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.state.SaveState;
import org.springframework.stereotype.Service;

/** 世界时钟推进；到点事件/时间锚点/日程检查由 ScheduledEventService 在时钟推进后执行 */
@Service
public class ClockService {

    public void advance(SaveState st, int minutes) {
        int total = st.getHour() * 60 + st.getMinute() + minutes;
        st.setDay(st.getDay() + total / (24 * 60));
        total %= 24 * 60;
        st.setHour(total / 60);
        st.setMinute(total % 60);
    }
}
