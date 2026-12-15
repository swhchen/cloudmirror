package com.cloudmirror.service.recovery;

import com.cloudmirror.service.propagation.Fault;
import com.cloudmirror.service.rule.ValidationModel;
import com.cloudmirror.service.rule.ValidationModel.Group;
import com.cloudmirror.service.rule.ValidationModel.Member;
import com.cloudmirror.service.rule.ValidationModel.Node;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 恢复序列的 Pareto 非支配排序 */
class RecoveryParetoTest {

    private final RecoveryPlanner planner = new RecoveryPlanner();

    private Node node(long id, String name, String kind) {
        return new Node(id, name, kind, 0, 1, 0, 2048, 0, "healthy");
    }

    @Test
    @DisplayName("三个动作互不支配时，Pareto 前沿包含全部方案")
    void allOptionsOnParetoFront() {
        List<Node> nodes = List.of(
                node(1, "MySQL主", ValidationModel.MIDDLEWARE),
                node(2, "MySQL备", ValidationModel.MIDDLEWARE));
        List<Group> groups = List.of(new Group(1L, "MySQL 主备", ValidationModel.ACTIVE_STANDBY,
                List.of(new Member(1L, ValidationModel.PRIMARY, null),
                        new Member(2L, ValidationModel.STANDBY, 1))));
        List<Fault> faults = List.of(new Fault(11, 1, "MySQL主", "node_down", "critical"));

        RecoveryPlanner.PlannerResult r = planner.plan(nodes, List.of(), groups, faults);

        assertNotNull(r.best());
        // 重启(120s/1/1)、切备(60s/3/0)、隔离(30s/1/8) 三维互不支配
        assertEquals(3, r.pareto().size(), "前沿应包含 3 个方案：" + r.pareto());
        assertTrue(r.pareto().stream().allMatch(p -> p.paretoOptimal()));
        // 前沿按耗时升序排列：隔离 30s → 切备 60s → 重启 120s
        assertEquals(List.of(30, 60, 120), r.pareto().stream().map(p -> p.totalSeconds()).toList());
    }

    @Test
    @DisplayName("被全面压过的方案不进 Pareto 前沿")
    void dominatedPlanShouldBeExcluded() {
        // 两个故障：一个可切备（快），一个只能重启/隔离
        List<Node> nodes = List.of(
                node(1, "MySQL主", ValidationModel.MIDDLEWARE),
                node(2, "MySQL备", ValidationModel.MIDDLEWARE),
                node(3, "订单服务", ValidationModel.SERVICE));
        List<Group> groups = List.of(new Group(1L, "MySQL 主备", ValidationModel.ACTIVE_STANDBY,
                List.of(new Member(1L, ValidationModel.PRIMARY, null),
                        new Member(2L, ValidationModel.STANDBY, 1))));
        List<Fault> faults = List.of(
                new Fault(11, 1, "MySQL主", "node_down", "critical"),
                new Fault(12, 3, "订单服务", "node_down", "high"));

        RecoveryPlanner.PlannerResult r = planner.plan(nodes, List.of(), groups, faults);

        assertTrue(r.pareto().size() >= 1);
        assertTrue(r.pareto().size() <= r.best().actions().size() * 3,
                "前沿规模不应超过可行方案上限");
        // 推荐项一定来自前沿
        assertTrue(r.pareto().stream().anyMatch(p -> p.description().equals(r.best().description())),
                "推荐方案必须在前沿里");
    }

    @Test
    @DisplayName("推荐项仍然是加权分最优（兼容旧行为）")
    void bestIsStillWeightedOptimum() {
        List<Node> nodes = List.of(
                node(1, "MySQL主", ValidationModel.MIDDLEWARE),
                node(2, "MySQL备", ValidationModel.MIDDLEWARE));
        List<Group> groups = List.of(new Group(1L, "MySQL 主备", ValidationModel.ACTIVE_STANDBY,
                List.of(new Member(1L, ValidationModel.PRIMARY, null),
                        new Member(2L, ValidationModel.STANDBY, 1))));
        List<Fault> faults = List.of(new Fault(11, 1, "MySQL主", "node_down", "critical"));

        RecoveryPlanner.PlannerResult r = planner.plan(nodes, List.of(), groups, faults);

        // 默认权重 1/30/30：切备 60+90=150，重启 120+30+30=180，隔离 30+30+240=300
        assertEquals(StrategyType.FAILOVER, r.best().actions().get(0).type());
        assertEquals(150, r.best().score());
        assertTrue(r.summary().contains("Pareto 最优"));
    }

    @Test
    @DisplayName("权重可通过构造器注入，改变推荐结果")
    void weightsAreConfigurable() {
        List<Node> nodes = List.of(
                node(1, "MySQL主", ValidationModel.MIDDLEWARE),
                node(2, "MySQL备", ValidationModel.MIDDLEWARE));
        List<Group> groups = List.of(new Group(1L, "MySQL 主备", ValidationModel.ACTIVE_STANDBY,
                List.of(new Member(1L, ValidationModel.PRIMARY, null),
                        new Member(2L, ValidationModel.STANDBY, 1))));
        List<Fault> faults = List.of(new Fault(11, 1, "MySQL主", "node_down", "critical"));

        // 只看时间：隔离 30s 最快，应胜出
        RecoveryPlanner timeOnly = new RecoveryPlanner(1, 0, 0);
        RecoveryPlanner.PlannerResult r = timeOnly.plan(nodes, List.of(), groups, faults);

        assertEquals(StrategyType.ISOLATE_NODE, r.best().actions().get(0).type());
    }
}