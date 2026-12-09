# 运营后台

活动列表沿用 [tclcx111/Lottery ERP 的工作方式](https://github.com/tclcx111/Lottery/tree/main/Lottery-ERP)。页面支持按活动 ID、完整活动名称及创建人组合筛选，并按活动记录分页。查询通过 BigLottery 原有的应用服务和 MyBatis Mapper，在同一个项目里读取活动数据。列表显示数据库记录的活动库存，Redis 扣库存和异步同步期间可能存在延迟。

## 本地启用

按 [可靠性改造说明](reliability.md) 准备现有服务和数据库。运营后台与抽奖服务共用启动包，使用现有活动表。

```bash
mvn verify
export LOTTERY_OPS_ENABLED=true
export LOTTERY_OPS_USERNAME=operator
read -rs LOTTERY_OPS_PASSWORD
export LOTTERY_OPS_PASSWORD
java -jar lottery-interfaces/target/Lottery.jar
unset LOTTERY_OPS_PASSWORD
```

打开 `http://localhost:8081/ops/`，浏览器会要求输入运营账号。密码至少 12 个字符且不超过 72 个 UTF-8 字节。运营端默认关闭，仅对 `/ops` 和其子路径启用独立认证。远程访问时通过 HTTPS 入口提供服务。

## 接口

`GET /ops/api/activities?page=1&size=20` 接受可选的 `activityId`、`activityName`、`creator`。启用多个条件时要求同时满足。最大分页大小为 100。活动 ID 以十进制字符串返回，浏览器可以准确显示超过 JavaScript 安全整数范围的 ID。

这一版提供活动查询页面。tclcx111 仓库里的独立用户、角色、菜单管理适用于它自己的运营系统。BigLottery 继续用现有的 MySQL、Redis、Kafka、XXL-Job 和分库路由配置。
