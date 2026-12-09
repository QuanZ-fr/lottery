package com.lottery.interfaces.web;

import com.lottery.domain.strategy.model.vo.DrawAwardVO;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/**
 * Converts the domain prize into the API shape. MapStruct generates the implementation at compile time.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface AwardMapper {

    DrawResponse.Award toAward(DrawAwardVO award);
}
