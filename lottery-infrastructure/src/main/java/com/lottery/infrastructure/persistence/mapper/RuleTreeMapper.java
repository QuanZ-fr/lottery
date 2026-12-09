package com.lottery.infrastructure.persistence.mapper;

import com.lottery.infrastructure.persistence.row.RuleLineRow;
import com.lottery.infrastructure.persistence.row.RuleNodeRow;
import com.lottery.infrastructure.persistence.row.RuleTreeRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RuleTreeMapper {

    RuleTreeRow findTree(long treeId);

    List<RuleNodeRow> findNodes(long treeId);

    List<RuleLineRow> findLines(long treeId);
}
