package com.cloudmirror.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cloudmirror.dto.AiDtos;
import com.cloudmirror.entity.AiDiagnosis;
import com.cloudmirror.entity.Project;
import com.cloudmirror.entity.PropagationAnalysis;
import com.cloudmirror.mapper.AiDiagnosisMapper;
import com.cloudmirror.mapper.PropagationAnalysisMapper;
import com.cloudmirror.service.propagation.AffectedNode;
import com.cloudmirror.service.propagation.Fault;
import com.cloudmirror.service.propagation.PathHop;
import com.cloudmirror.service.propagation.PropagationResult;
import com.cloudmirror.service.propagation.PropagationService;
import com.cloudmirror.service.rule.ValidateContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 辅助诊断：把当前工程的故障与推演结果整理成 payload，交给 Python AI 服务；
 * Python 不可用时就地生成规则版诊断（source = local-fallback）。
 *
 * <p>两次落地改进：
 * <ol>
 *   <li><b>证据绑定</b>：payload 里带上节点 ID、受影响列表与完整传播路径，prompt 要求结论必须引用这些证据</li>
 *   <li><b>可追溯</b>：每次诊断（含降级）都写进 ai_diagnosis 表，记录模型、耗时、降级原因</li>
 * </ol>
 */
@Service
public class AiRunner {

    private static final Logger log = LoggerFactory.getLogger(AiRunner.class);

    private final ProjectService projectService;
    private final FaultService faultService;
    private final ValidationRunner validationRunner;
    private final PropagationService propagationService;
    private final AiService aiService;
    private final AiDiagnosisMapper diagnosisMapper;
    private final PropagationAnalysisMapper analysisMapper;
    private final ObjectMapper mapper;

    public AiRunner(ProjectService projectService,
                    FaultService faultService,
                    ValidationRunner validationRunner,
                    PropagationService propagationService,
                    AiService aiService,
                    AiDiagnosisMapper diagnosisMapper,
                    PropagationAnalysisMapper analysisMapper,
                    ObjectMapper mapper) {
        this.projectService = projectService;
        this.faultService = faultService;
        this.validationRunner = validationRunner;
        this.propagationService = propagationService;
        this.aiService = aiService;
        this.diagnosisMapper = diagnosisMapper;
        this.analysisMapper = analysisMapper;
        this.mapper = mapper;
    }

    @Transactional
    public AiDtos.Response diagnose(Long projectId) {
        Project project = projectService.require(projectId);
        List<Fault> faults = faultService.activeFaults(projectId);
        ValidateContext ctx = validationRunner.loadContext(projectId);
        PropagationResult propagation = propagationService.propagate(ctx.nodes(), ctx.edges(), faults);

        Long latestAnalysisId = latestAnalysisId(projectId);
        Map<String, Object> payload = buildPayload(project, ctx, faults, propagation);

        AiService.AiCall call = aiService.diagnose(payload);
        String content = call.ok() ? call.content() : localText(faults, propagation);
        String source = call.ok() ? call.source() : "local-fallback";

        AiDiagnosis record = new AiDiagnosis();
        record.setProjectId(projectId);
        record.setAnalysisId(latestAnalysisId);
        record.setSource(source);
        record.setModel(call.model().isBlank() ? null : call.model());
        record.setLatencyMs(call.latencyMs());
        record.setDegradedReason(call.failureReason());
        record.setEvidenceJson(evidenceJson(faults, propagation));
        record.setContent(content);
        record.setCreatedAt(LocalDateTime.now());
        diagnosisMapper.insert(record);

        return new AiDtos.Response(source, content, call.ok(), latestAnalysisId,
                record.getModel(), call.latencyMs(), call.failureReason(), record.getCreatedAt());
    }

    /** 诊断历史（最新在前） */
    public List<AiDtos.HistoryItem> history(Long projectId, int limit) {
        projectService.require(projectId);
        int size = Math.min(50, Math.max(1, limit));
        return diagnosisMapper.selectList(Wrappers.<AiDiagnosis>lambdaQuery()
                        .eq(AiDiagnosis::getProjectId, projectId)
                        .orderByDesc(AiDiagnosis::getId)
                        .last("limit " + size))
                .stream()
                .map(d -> new AiDtos.HistoryItem(d.getId(), d.getAnalysisId(), d.getSource(), d.getModel(),
                        d.getLatencyMs(), d.getDegradedReason(), d.getCreatedAt(), d.getContent()))
                .toList();
    }

    // ---------- 内部 ----------

    private Long latestAnalysisId(Long projectId) {
        PropagationAnalysis latest = analysisMapper.selectOne(Wrappers.<PropagationAnalysis>lambdaQuery()
                .eq(PropagationAnalysis::getProjectId, projectId)
                .orderByDesc(PropagationAnalysis::getId)
                .last("limit 1"));
        return latest == null ? null : latest.getId();
    }

    private Map<String, Object> buildPayload(Project project, ValidateContext ctx,
                                             List<Fault> faults, PropagationResult propagation) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("projectName", project.getName());
        payload.put("nodeCount", ctx.nodes().size());
        payload.put("edgeCount", ctx.edges().size());
        payload.put("faults", faults.stream().map(f -> Map.of(
                "nodeId", f.nodeId(),
                "nodeName", f.nodeName(),
                "faultType", f.type(),
                "severity", f.severity())).toList());
        payload.put("affected", propagation.affectedNodes().stream().map(a -> Map.of(
                "nodeId", a.nodeId(),
                "nodeName", a.nodeName(),
                "impactLevel", a.impactLevel(),
                "strength", a.pathStrength(),
                "arrivalMs", a.arrivalMillis(),
                "path", pathText(a))).toList());
        payload.put("topology", ctx.nodes().stream()
                .map(n -> Map.of("id", n.id(), "name", n.name(), "kind", n.kind())).toList());
        payload.put("summary", propagation.summary());
        return payload;
    }

    private String pathText(AffectedNode node) {
        return node.path().stream().map(PathHop::nodeName).collect(Collectors.joining(" → "));
    }

    private String evidenceJson(List<Fault> faults, PropagationResult propagation) {
        try {
            Map<String, Object> evidence = new LinkedHashMap<>();
            evidence.put("faults", faults.stream()
                    .map(f -> f.nodeName() + "（" + f.type() + "/" + f.severity() + "）").toList());
            evidence.put("affected", propagation.affectedNodes().stream()
                    .map(AffectedNode::nodeName).toList());
            evidence.put("summary", propagation.summary());
            String json = mapper.writeValueAsString(evidence);
            return json.length() > 1500 ? json.substring(0, 1500) : json;
        } catch (Exception e) {
            log.debug("证据摘要序列化失败：{}", e.getMessage());
            return null;
        }
    }

    private String localText(List<Fault> faults, PropagationResult propagation) {
        if (faults.isEmpty()) {
            return "【根因判断】当前没有激活故障，无法诊断。\n"
                    + "【处置建议】先在节点上注入故障，再执行推演分析。\n"
                    + "【风险提示】AI 服务未连接，本结论由本地规则生成。";
        }
        String source = faults.stream()
                .map(f -> f.nodeName() + "（" + f.type() + "/" + f.severity() + "）")
                .collect(Collectors.joining("、"));

        List<String> direct = new ArrayList<>();
        List<String> indirect = new ArrayList<>();
        for (AffectedNode a : propagation.affectedNodes()) {
            (AffectedNode.DIRECT.equals(a.impactLevel()) ? direct : indirect).add(a.nodeName());
        }
        StringBuilder impact = new StringBuilder();
        if (!direct.isEmpty()) {
            impact.append("直接受影响：").append(String.join("、", direct)).append('\n');
        }
        if (!indirect.isEmpty()) {
            impact.append("间接受影响：").append(String.join("、", indirect)).append('\n');
        }
        if (impact.isEmpty()) {
            impact.append("无其它节点受影响\n");
        }

        return "【根因判断】" + source + " 发生异常，沿「被依赖 → 依赖方」方向扩散。\n\n"
                + "【影响范围】\n" + impact
                + "\n【处置建议】\n"
                + "1. 若该节点有主备冗余组，优先切备（恢复最快）。\n"
                + "2. 无冗余且故障为宕机/服务不可用时，尝试重启。\n"
                + "3. 若影响持续扩散且隔离不会切断全部入口，可先隔离止损。\n\n"
                + "【风险提示】AI 服务未连接（8010 端口），本结论由本地规则生成，非大模型输出。";
    }
}