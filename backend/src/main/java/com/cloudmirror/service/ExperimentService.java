package com.cloudmirror.service;

import com.cloudmirror.common.BusinessException;
import com.cloudmirror.common.ErrorCode;
import com.cloudmirror.dto.ExperimentDtos;
import com.cloudmirror.service.propagation.AffectedNode;
import com.cloudmirror.service.propagation.Fault;
import com.cloudmirror.service.propagation.PathHop;
import com.cloudmirror.service.propagation.PropagationResult;
import com.cloudmirror.service.propagation.PropagationService;
import com.cloudmirror.service.rule.ValidateContext;
import com.cloudmirror.service.rule.ValidationModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 批量推演实验服务。
 *
 * <p>解决的问题：以前只能「在界面上点一次 → 看一眼」，做不了对比实验。
 * 这里提供两条路：
 * <ul>
 *   <li>{@link #run} / {@link #csv}：直接喂拓扑 JSON，返回结构化结果或 CSV；</li>
 *   <li>{@link #projectCsv}：拿库里的真实工程，对「每个节点单独故障」跑一遍矩阵。</li>
 * </ul>
 *
 * <p>每次都同时跑两套：
 * <ul>
 *   <li><b>weighted</b>：完整模型（边权、重试放大、超时到达、熔断截断、降级吸收、容量放大、冗余度打折）；</li>
 *   <li><b>baseline</b>：朴素跳数传播（边权=1、无重试/超时/熔断/降级）。</li>
 * </ul>
 * 两者的差值就是模型带来的增量，也是实验里最该被量化的一列。
 */
@Service
public class ExperimentService {

    private static final int MAX_NODES = 1000;
    private static final int MAX_FAULTS = 500;
    private static final int TOP_K = 10;

    private final PropagationService propagationService;
    private final ValidationRunner validationRunner;
    private final ProjectService projectService;

    public ExperimentService(PropagationService propagationService,
                             ValidationRunner validationRunner,
                             ProjectService projectService) {
        this.propagationService = propagationService;
        this.validationRunner = validationRunner;
        this.projectService = projectService;
    }

    public ExperimentDtos.Response run(ExperimentDtos.Request req) {
        List<ValidationModel.Node> nodes = nodes(req.nodes());
        List<ValidationModel.Edge> edges = edges(req.edges());
        List<Fault> faults = faults(req.faults(), nodes);

        PropagationResult weighted = propagationService.propagate(nodes, edges, faults, req.windowSeconds());
        boolean withBaseline = req.includeBaseline() == null || req.includeBaseline();
        PropagationResult baseline = withBaseline
                ? propagationService.propagate(nodes, baseline(edges), faults, req.windowSeconds())
                : null;

        List<ExperimentDtos.FaultRow> rows = new ArrayList<>();
        for (Fault fault : faults) {
            List<Fault> single = List.of(fault);
            PropagationResult w = propagationService.propagate(nodes, edges, single, req.windowSeconds());
            PropagationResult b = withBaseline
                    ? propagationService.propagate(nodes, baseline(edges), single, req.windowSeconds())
                    : null;
            rows.add(new ExperimentDtos.FaultRow(
                    fault.id(), fault.nodeId(), fault.nodeName(),
                    w.affectedNodes().size(), w.impactRatio(),
                    b == null ? 0 : b.affectedNodes().size(), b == null ? 0.0 : b.impactRatio(),
                    b == null ? 0 : w.affectedNodes().size() - b.affectedNodes().size(),
                    top(w.affectedNodes())));
        }
        rows.sort(Comparator.comparingInt(ExperimentDtos.FaultRow::weightedAffected).reversed()
                .thenComparingLong(ExperimentDtos.FaultRow::faultId));

        return new ExperimentDtos.Response(nodes.size(), edges.size(), faults.size(),
                combined(weighted),
                baseline == null ? null : combined(baseline),
                rows,
                summary(nodes, edges, faults, weighted, baseline));
    }

    /** 结构化结果转 CSV：一行一个故障源 */
    public String csv(ExperimentDtos.Request req) {
        ExperimentDtos.Response response = run(req);
        StringBuilder sb = new StringBuilder();
        sb.append("fault_id,fault_node,weighted_affected,weighted_ratio,baseline_affected,baseline_ratio,delta,top_nodes\n");
        for (ExperimentDtos.FaultRow row : response.perFault()) {
            sb.append(row.faultId()).append(',')
                    .append(escape(row.faultNodeName())).append(',')
                    .append(row.weightedAffected()).append(',')
                    .append(fmt(row.weightedRatio())).append(',')
                    .append(row.baselineAffected()).append(',')
                    .append(fmt(row.baselineRatio())).append(',')
                    .append(row.delta()).append(',')
                    .append(escape(topNames(row.top()))).append('\n');
        }
        return sb.toString();
    }

    /** 拿库里的工程，对每个节点单独注入「宕机」跑矩阵 */
    public String projectCsv(Long projectId) {
        projectService.require(projectId);
        ValidateContext ctx = validationRunner.loadContext(projectId);
        List<ExperimentDtos.FaultIn> faults = new ArrayList<>();
        long id = 1;
        for (ValidationModel.Node node : ctx.nodes()) {
            faults.add(new ExperimentDtos.FaultIn(id++, node.id(), node.name(), "node_down", "high"));
        }
        ExperimentDtos.Request req = new ExperimentDtos.Request(
                ctx.nodes().stream().map(n -> new ExperimentDtos.NodeIn(n.id(), n.name(), n.kind(),
                        n.cpuCores(), n.cpuRequest(), n.memTotalMb(), n.memRequestMb(), n.diskGb(), n.status())).toList(),
                ctx.edges().stream().map(e -> new ExperimentDtos.EdgeIn(e.id(), e.sourceNodeId(), e.targetNodeId(),
                        e.kind(), e.sourcePortId(), e.targetPortId(), e.strong(), e.weight(), e.latencyMs(),
                        e.retryCount(), e.timeoutMs(), e.circuitOpen(), e.degradable())).toList(),
                faults, null, true);
        return csv(req);
    }

    // ---------- 映射与工具 ----------

    private List<ValidationModel.Node> nodes(List<ExperimentDtos.NodeIn> in) {
        if (in == null || in.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "nodes 不能为空");
        }
        if (in.size() > MAX_NODES) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "节点数超过上限 " + MAX_NODES);
        }
        List<ValidationModel.Node> result = new ArrayList<>();
        long autoId = 1;
        for (ExperimentDtos.NodeIn n : in) {
            long id = n.id() == null ? autoId++ : n.id();
            result.add(new ValidationModel.Node(id,
                    n.name() == null ? "node-" + id : n.name(),
                    n.kind() == null ? ValidationModel.CONTAINER : n.kind(),
                    d(n.cpuCores()), d(n.cpuRequest()),
                    i(n.memTotalMb()), i(n.memRequestMb()),
                    d(n.diskGb()),
                    n.status() == null ? "healthy" : n.status()));
        }
        return result;
    }

    private List<ValidationModel.Edge> edges(List<ExperimentDtos.EdgeIn> in) {
        if (in == null) {
            return List.of();
        }
        List<ValidationModel.Edge> result = new ArrayList<>();
        long autoId = 1;
        for (ExperimentDtos.EdgeIn e : in) {
            if (e.sourceNodeId() == null || e.targetNodeId() == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "连线缺少 sourceNodeId / targetNodeId");
            }
            result.add(new ValidationModel.Edge(
                    e.id() == null ? autoId++ : e.id(),
                    e.sourceNodeId(), e.targetNodeId(),
                    e.kind() == null ? ValidationModel.DEPENDS_ON : e.kind(),
                    e.sourcePortId(), e.targetPortId(),
                    e.strong() == null || e.strong(),
                    e.weight() == null || e.weight() <= 0 ? 1.0 : e.weight(),
                    null, e.latencyMs(),
                    i(e.retryCount()), i(e.timeoutMs()),
                    Boolean.TRUE.equals(e.circuitOpen()),
                    Boolean.TRUE.equals(e.degradable())));
        }
        return result;
    }

    private List<Fault> faults(List<ExperimentDtos.FaultIn> in, List<ValidationModel.Node> nodes) {
        if (in == null || in.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "faults 不能为空");
        }
        if (in.size() > MAX_FAULTS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "故障数超过上限 " + MAX_FAULTS);
        }
        List<Fault> result = new ArrayList<>();
        long autoId = 1;
        for (ExperimentDtos.FaultIn f : in) {
            if (f.nodeId() == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "故障缺少 nodeId");
            }
            String name = f.nodeName() == null
                    ? nodes.stream().filter(n -> n.id() == f.nodeId()).map(ValidationModel.Node::name)
                    .findFirst().orElse("node-" + f.nodeId())
                    : f.nodeName();
            result.add(new Fault(f.id() == null ? autoId++ : f.id(), f.nodeId(), name,
                    f.type() == null ? "node_down" : f.type(),
                    f.severity() == null ? "high" : f.severity()));
        }
        return result;
    }

    /** 基线：把「放大/延迟/失效语义」全部抹掉，只剩纯跳数传播 */
    private List<ValidationModel.Edge> baseline(List<ValidationModel.Edge> edges) {
        List<ValidationModel.Edge> result = new ArrayList<>();
        for (ValidationModel.Edge e : edges) {
            result.add(new ValidationModel.Edge(e.id(), e.sourceNodeId(), e.targetNodeId(), e.kind(),
                    e.sourcePortId(), e.targetPortId(), e.strong(),
                    1.0, null, 0, 0, 0, false, false));
        }
        return result;
    }

    private ExperimentDtos.Combined combined(PropagationResult r) {
        return new ExperimentDtos.Combined(r.affectedNodes().size(), r.impactRatio(),
                r.directCount(), r.indirectCount(), r.certainCount(),
                r.affectedNodes().stream().map(this::affectedOut).toList());
    }

    private ExperimentDtos.AffectedOut affectedOut(AffectedNode a) {
        return new ExperimentDtos.AffectedOut(a.nodeId(), a.nodeName(), a.distance(),
                a.impactLevel(), a.impactClass(), a.pathStrength(), a.dependencyRatio(),
                a.arrivalMillis(),
                a.path().stream().map(PathHop::nodeName).toList());
    }

    private List<ExperimentDtos.AffectedOut> top(List<AffectedNode> affected) {
        return affected.stream()
                .sorted(Comparator.comparingDouble(AffectedNode::pathStrength).reversed()
                        .thenComparingInt(AffectedNode::distance)
                        .thenComparingLong(AffectedNode::nodeId))
                .limit(TOP_K)
                .map(this::affectedOut)
                .toList();
    }

    private String topNames(List<ExperimentDtos.AffectedOut> top) {
        return top.stream().map(ExperimentDtos.AffectedOut::nodeName)
                .limit(5)
                .reduce((a, b) -> a + " | " + b)
                .orElse("");
    }

    private String summary(List<ValidationModel.Node> nodes, List<ValidationModel.Edge> edges,
                           List<Fault> faults, PropagationResult weighted, PropagationResult baseline) {
        if (baseline == null) {
            return String.format("%d 节点 / %d 连线 / %d 故障：加权模型波及 %d 个节点（%.1f%%）",
                    nodes.size(), edges.size(), faults.size(),
                    weighted.affectedNodes().size(), weighted.impactRatio() * 100);
        }
        return String.format("%d 节点 / %d 连线 / %d 故障：加权模型波及 %d 个节点（%.1f%%），朴素跳数基线 %d 个（%.1f%%），差 %+d",
                nodes.size(), edges.size(), faults.size(),
                weighted.affectedNodes().size(), weighted.impactRatio() * 100,
                baseline.affectedNodes().size(), baseline.impactRatio() * 100,
                weighted.affectedNodes().size() - baseline.affectedNodes().size());
    }

    private String fmt(double v) {
        return String.format("%.4f", v);
    }

    private String escape(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace("\"", "\"\"");
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s + "\"" : s;
    }

    private double d(Double v) {
        return v == null ? 0.0 : v;
    }

    private int i(Integer v) {
        return v == null ? 0 : v;
    }
}