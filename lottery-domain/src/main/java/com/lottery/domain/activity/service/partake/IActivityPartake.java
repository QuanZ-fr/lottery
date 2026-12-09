package com.lottery.domain.activity.service.partake;

import com.lottery.common.Result;
import com.lottery.domain.activity.model.req.PartakeReq;
import com.lottery.domain.activity.model.res.PartakeResult;
import com.lottery.domain.activity.model.vo.ActivityPartakeRecordVO;
import com.lottery.domain.activity.model.vo.DrawOrderVO;
import com.lottery.domain.activity.model.vo.InvoiceVO;

import java.util.List;

public interface IActivityPartake {

    PartakeResult doPartake(PartakeReq req);

    Result recordDrawOrder(DrawOrderVO drawOrder);

    boolean hasRecordedDraw(String uId, Long takeId);

    /**
     * @return
     */
    Result lockTackActivity(String uId, Long activityId, Long takeId);

    void updateInvoiceMqState(String uId, Long orderId, Integer mqState);

    List<InvoiceVO> scanInvoiceMqState(int dbCount, int tbCount);

    void updateActivityStock(ActivityPartakeRecordVO activityPartakeRecordVO);
}
