package org.jeecg.modules.business.mapper;

import org.apache.ibatis.annotations.Param;
import org.jeecg.modules.business.entity.PlatformOrder;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CNETrackingMapper {
    List<PlatformOrder> page(@Param("after") String after);

    int assignTrackingNumber(@Param("order") PlatformOrder order, @Param("internal") String internal,
                             @Param("number") String number);
}
