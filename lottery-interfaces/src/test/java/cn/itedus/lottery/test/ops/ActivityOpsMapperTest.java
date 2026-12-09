package cn.itedus.lottery.test.ops;

import cn.itedus.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import cn.itedus.lottery.infrastructure.dao.IActivityDao;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ActivityOpsMapperTest {

    @Test
    void countAndPageUseTheSameCombinedFilters() throws Exception {
        EmbeddedDatabase database = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
                .setName("ops-mapper;MODE=MySQL").build();
        try {
            JdbcTemplate jdbc = new JdbcTemplate(database);
            jdbc.execute("CREATE TABLE activity (id BIGINT PRIMARY KEY, activity_id BIGINT, activity_name VARCHAR(64),"
                    + " activity_desc VARCHAR(64), begin_date_time TIMESTAMP, end_date_time TIMESTAMP,"
                    + " stock_count INT, stock_surplus_count INT, take_count INT, strategy_id BIGINT, state INT,"
                    + " creator VARCHAR(64), create_time TIMESTAMP, update_time TIMESTAMP)");
            jdbc.update("INSERT INTO activity (id, activity_id, activity_name, creator) VALUES "
                    + "(1, 101, 'Rewards', 'Nora'), (2, 102, 'Rewards', 'Nora'),"
                    + " (3, 103, 'Rewards', 'Iris'), (4, 104, 'Other', 'Nora')");
            SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
            factory.setDataSource(database);
            factory.setMapperLocations(new ClassPathResource("mybatis/mapper/Activity_Mapper.xml"));
            IActivityDao mapper = new SqlSessionTemplate(factory.getObject()).getMapper(IActivityDao.class);

            ActivityInfoLimitPageReq req = new ActivityInfoLimitPageReq(2, 1);
            req.setActivityName("Rewards");
            req.setCreator("Nora");
            assertEquals(2L, mapper.queryActivityInfoCount(req));
            assertEquals(101L, mapper.queryActivityInfoList(req).get(0).getActivityId());

            ActivityInfoLimitPageReq exact = new ActivityInfoLimitPageReq(1, 20);
            exact.setActivityName("Rewards");
            exact.setCreator("Nora");
            exact.setActivityId(103L);
            assertEquals(0L, mapper.queryActivityInfoCount(exact));
            assertEquals(0, mapper.queryActivityInfoList(exact).size());
        } finally {
            database.shutdown();
        }
    }
}
