package com.lottery.interfaces.web.admin;

import com.lottery.domain.activity.Activity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/** Domain to API conversion. MapStruct generates the implementation at compile time. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ActivityApiMapper {

    @Mapping(target = "stock", source = "stockCount")
    @Mapping(target = "remainingStock", source = "stockSurplusCount")
    @Mapping(target = "participationsPerUser", source = "takeCount")
    ActivityResponse toResponse(Activity activity);
}
