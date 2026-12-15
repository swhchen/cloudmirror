package com.cloudmirror.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cloudmirror.entity.AiDiagnosis;
import com.cloudmirror.entity.AssemblyEdge;
import com.cloudmirror.entity.AssemblyNode;
import com.cloudmirror.entity.Project;
import com.cloudmirror.entity.RecoveryPlan;
import com.cloudmirror.entity.RecoveryStrategy;
import com.cloudmirror.mapper.AiDiagnosisMapper;
import com.cloudmirror.mapper.AssemblyNodeMapper;
import com.cloudmirror.mapper.ProjectMapper;
import com.cloudmirror.mapper.RecoveryPlanMapper;
import com.cloudmirror.mapper.RecoveryStrategyMapper;
import com.cloudmirror.service.propagation.AffectedNode;
import com.cloudmirror.service.propagation.Fault;
import com.cloudmirror.service.propagation.PropagationResult;
import com.cloudmirror.service.propagation.PropagationService;
import com.cloudmirror.service.rule.CheckItem;
import com.cloudmirror.service.rule.ValidateContext;
import com.cloudmirror.service.rule.ValidateResult;
import com.cloudmirror.service.rule.ValidateService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 一键生成实验报告（可直接在浏览器里「打印 → 存为 PDF」）。
 *
 * <p>为什么是 HTML 而不是 .docx：不引新依赖、排版可控、打印样式能做分页，
 * 而且拿到 HTML 之后要转 Word/PDF 都是一步操作。报告内容全部来自当前数据库状态，
 * 每次生成都是「此刻的真实结论」，不是预先写死的模板。
 */
@Service
public class ReportService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ProjectService projectService;
    private final ProjectMapper projectMapper;
    private final AssemblyNodeMapper nodeMapper;
    private final ValidationRunner validationRunner;
    private final ValidateService validateService;
    private final FaultService faultService;
    private final PropagationService propagationService;
    private final RecoveryPlanMapper planMapper;
    private final RecoveryStrategyMapper strategyMapper;
    private final AiDiagnosisMapper aiMapper;

    public ReportService(ProjectService projectService,
                         ProjectMapper projectMapper,
                         AssemblyNodeMapper nodeMapper,
                         ValidationRunner validationRunner,
                         ValidateService validateService,
                         FaultService faultService,
                         PropagationService propagationService,
                         RecoveryPlanMapper planMapper,
                         RecoveryStrategyMapper strategyMapper,
                         AiDiagnosisMapper aiMapper) {
        this.projectService = projectService;
        this.projectMapper = projectMapper;
        this.nodeMapper = nodeMapper;
        this.validationRunner = validationRunner;
        this.validateService = validateService;
        this.faultService = faultService;
        this.propagationService = propagationService;
        this.planMapper = planMapper;
        this.strategyMapper = strategyMapper;
        this.aiMapper = aiMapper;
    }

    public String html(Long projectId) {
        projectService.require(projectId);
        Project project = projectMapper.selectById(projectId);
        ValidateContext ctx = validationRunner.loadContext(projectId);
        ValidateResult validation = validateService.validate(ctx);
        List<Fault> faults = faultService.activeFaults(projectId);
        PropagationResult propagation = faults.isEmpty() ? null
                : propagationService.propagate(ctx.nodes(), ctx.edges(), faults);
        Map<Long, AssemblyNode> rawNodes = nodeMapper.selectList(
                        Wrappers.<AssemblyNode>lambdaQuery().eq(AssemblyNode::getProjectId, projectId))
                .stream().collect(Collectors.toMap(AssemblyNode::getId, n -> n, (a, b) -> a));

        StringBuilder sb = new StringBuilder(16384);
        head(sb, project == null ? "未命名工程" : project.getName());
        overview(sb, project, ctx);
        topology(sb, ctx, rawNodes);
        validationSection(sb, validation);
        propagationSection(sb, faults, propagation, ctx.nodes().size());
        recoverySection(sb, projectId);
        aiSection(sb, projectId);
        conclusion(sb, validation, propagation);
        sb.append("</body></html>");
        return sb.toString();
    }

    // ---------- 各节 ----------

    private void head(StringBuilder sb, String projectName) {
        sb.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>云镜推演 · ").append(esc(projectName)).append(" · 分析报告</title>")
                .append("<style>")
                .append("*{box-sizing:border-box}body{margin:0;padding:32px 40px;font:14px/1.7 -apple-system,'Segoe UI','Microsoft YaHei',sans-serif;color:#1f2328;background:#fff}")
                .append("h1{font-size:24px;margin:0 0 4px}h2{font-size:17px;margin:32px 0 10px;padding-left:9px;border-left:3px solid #333}")
                .append(".meta{color:#6a737d;font-size:12px;margin-bottom:18px}")
                .append(".grid{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;margin:14px 0}")
                .append(".card{border:1px solid #d8dee4;border-radius:6px;padding:10px 12px}")
                .append(".card b{display:block;font-size:20px;line-height:1.3}")
                .append(".card span{color:#6a737d;font-size:12px}")
                .append("table{width:100%;border-collapse:collapse;margin:8px 0 4px;font-size:13px}")
                .append("th,td{border:1px solid #d8dee4;padding:6px 8px;text-align:left;vertical-align:top}")
                .append("th{background:#f6f8fa;font-weight:600}")
                .append(".ok{color:#1a7f37}.warn{color:#9a6700}.err{color:#cf222e}.dim{color:#6a737d}")
                .append(".tag{display:inline-block;padding:0 6px;border:1px solid #d8dee4;border-radius:4px;font-size:12px;color:#57606a}")
                .append(".note{background:#f6f8fa;border-left:3px solid #d0d7de;padding:10px 12px;color:#3f4650;font-size:13px}")
                .append("svg{max-width:100%;height:auto;border:1px solid #d8dee4;border-radius:6px;background:#fcfcfd}")
                .append("footer{margin-top:32px;padding-top:12px;border-top:1px solid #d8dee4;color:#6a737d;font-size:12px}")
                .append("@media print{body{padding:0}h2{page-break-after:avoid}table{page-break-inside:auto}tr{page-break-inside:avoid}footer{margin-top:24px}}")
                .append("</style></head><body>");
    }

    private void overview(StringBuilder sb, Project project, ValidateContext ctx) {
        sb.append("<h1>云镜推演 · 故障传播与恢复决策报告</h1>")
                .append("<div class=\"meta\">工程：").append(esc(project == null ? "未命名" : project.getName()))
                .append(" ｜ 生成时间：").append(java.time.LocalDateTime.now().format(TIME))
                .append(" ｜ CloudMirror v0.11</div>")
                .append("<div class=\"grid\">")
                .append(card(String.valueOf(ctx.nodes().size()), "节点"))
                .append(card(String.valueOf(ctx.edges().size()), "连线"))
                .append(card(String.valueOf(ctx.ports().size()), "端口"))
                .append(card(String.valueOf(ctx.groups() == null ? 0 : ctx.groups().size()), "冗余组"))
                .append("</div>");
        if (project != null && project.getDescription() != null && !project.getDescription().isBlank()) {
            sb.append("<div class=\"note\">").append(esc(project.getDescription())).append("</div>");
        }
        if (!ctx.nodes().isEmpty()) {
            Map<String, Long> byKind = ctx.nodes().stream()
                    .collect(Collectors.groupingBy(n -> n.kind() == null ? "unknown" : n.kind(),
                            Collectors.counting()));
            sb.append("<p class=\"dim\">节点构成： ")
                    .append(byKind.entrySet().stream()
                            .map(e -> esc(e.getKey()) + " " + e.getValue())
                            .collect(Collectors.joining(" · ")))
                    .append("</p>");
        }
    }

    private void topology(StringBuilder sb, ValidateContext ctx, Map<Long, AssemblyNode> rawNodes) {
        sb.append("<h2>一、拓扑结构</h2>");
        if (ctx.nodes().isEmpty()) {
            sb.append("<p class=\"dim\">工程里还没有节点。</p>");
            return;
        }
        // 画布坐标：取包围盒后等比缩放到 900×420 之内
        double minX = ctx.nodes().stream().mapToDouble(n -> xOf(n.id(), rawNodes)).min().orElse(0);
        double minY = ctx.nodes().stream().mapToDouble(n -> yOf(n.id(), rawNodes)).min().orElse(0);
        double maxX = ctx.nodes().stream().mapToDouble(n -> xOf(n.id(), rawNodes)).max().orElse(800);
        double maxY = ctx.nodes().stream().mapToDouble(n -> yOf(n.id(), rawNodes)).max().orElse(400);
        double spanX = Math.max(200, maxX - minX + 180);
        double spanY = Math.max(160, maxY - minY + 120);
        double scale = Math.min(Math.min(900 / spanX, 420 / spanY), 1.0);
        final double k = scale;
        double width = spanX * k;
        double height = spanY * k;

        Map<Long, double[]> pos = ctx.nodes().stream().collect(Collectors.toMap(
                n -> n.id(),
                n -> new double[]{(xOf(n.id(), rawNodes) - minX + 90) * k,
                        (yOf(n.id(), rawNodes) - minY + 60) * k}));

        sb.append("<svg viewBox=\"0 0 ").append(f(width + 20)).append(' ').append(f(height + 20))
                .append("\" width=\"").append(f(width + 20)).append("\" height=\"").append(f(height + 20)).append("\">");
        sb.append("<defs><marker id=\"ah\" markerWidth=\"8\" markerHeight=\"8\" refX=\"7\" refY=\"3\" orient=\"auto\">")
                .append("<path d=\"M0,0 L7,3 L0,6 Z\" fill=\"#8b949e\"/></marker></defs>");
        for (var e : ctx.edges()) {
            double[] s = pos.get(e.sourceNodeId());
            double[] t = pos.get(e.targetNodeId());
            if (s == null || t == null || !"depends_on".equals(e.kind())) {
                continue;
            }
            sb.append("<line x1=\"").append(f(s[0] + 55)).append("\" y1=\"").append(f(s[1] + 18))
                    .append("\" x2=\"").append(f(t[0] - 55)).append("\" y2=\"").append(f(t[1] + 18))
                    .append("\" stroke=\"#c9d1d9\" stroke-width=\"1\"/>");
        }
        for (var n : ctx.nodes()) {
            double[] p = pos.get(n.id());
            String color = kindColor(n.kind());
            sb.append("<g><rect x=\"").append(f(p[0] - 55)).append("\" y=\"").append(f(p[1]))
                    .append("\" width=\"110\" height=\"36\" rx=\"4\" fill=\"#fff\" stroke=\"").append(color)
                    .append("\" stroke-width=\"1.2\"/>")
                    .append("<rect x=\"").append(f(p[0] - 55)).append("\" y=\"").append(f(p[1]))
                    .append("\" width=\"3\" height=\"36\" fill=\"").append(color).append("\"/>")
                    .append("<text x=\"").append(f(p[0])).append("\" y=\"").append(f(p[1] + 15))
                    .append("\" font-size=\"10\" text-anchor=\"middle\" fill=\"#1f2328\">")
                    .append(esc(clip(n.name(), 12))).append("</text>")
                    .append("<text x=\"").append(f(p[0])).append("\" y=\"").append(f(p[1] + 28))
                    .append("\" font-size=\"8\" text-anchor=\"middle\" fill=\"#6a737d\">")
                    .append(esc(n.kind())).append("</text></g>");
        }
        sb.append("</svg>")
                .append("<p class=\"dim\">实线为「depends_on」依赖关系；箭头方向 = 故障传播方向（下游故障影响上游）。</p>");
    }

    private void validationSection(StringBuilder sb, ValidateResult r) {
        sb.append("<h2>二、可运行性校验</h2>")
                .append("<div class=\"grid\">")
                .append(card(String.valueOf(r.score()), "可运行性评分（0–100）"))
                .append(card(String.valueOf(r.errorCount()), "错误"))
                .append(card(String.valueOf(r.warnCount()), "警告"))
                .append(card(String.valueOf(r.infoCount()), "提示"))
                .append("</div>")
                .append("<p><b>结论：</b>")
                .append(r.runnable() ? "<span class=\"ok\">可运行</span>" : "<span class=\"err\">不可运行</span>")
                .append(" — ").append(esc(r.summary())).append("</p>");

        sb.append("<table><thead><tr><th style=\"width:70px\">规则</th><th>名称</th>")
                .append("<th style=\"width:70px\">级别</th><th style=\"width:80px\">结果</th></tr></thead><tbody>");
        for (ValidateResult.RuleStatus s : r.ruleStatus()) {
            sb.append("<tr><td>").append(esc(s.code())).append("</td><td>").append(esc(s.name())).append("</td><td>")
                    .append(sevName(s.severity())).append("</td><td>")
                    .append(!s.enabled() ? "<span class=\"dim\">已禁用</span>"
                            : s.passed() ? "<span class=\"ok\">通过</span>"
                            : "<span class=\"err\">" + s.issueCount() + " 项</span>")
                    .append("</td></tr>");
        }
        sb.append("</tbody></table>");

        if (!r.items().isEmpty()) {
            sb.append("<h3 style=\"font-size:14px;margin:16px 0 6px\">问题明细</h3>")
                    .append("<table><thead><tr><th style=\"width:60px\">规则</th><th style=\"width:60px\">级别</th>")
                    .append("<th>说明</th><th style=\"width:30%\">建议</th></tr></thead><tbody>");
            for (CheckItem item : r.items()) {
                sb.append("<tr><td>").append(esc(item.ruleCode())).append("</td><td>")
                        .append(sevName(item.severity())).append("</td><td>")
                        .append(esc(item.message())).append("</td><td class=\"dim\">")
                        .append(esc(item.suggestion())).append("</td></tr>");
            }
            sb.append("</tbody></table>");
        }
    }

    private void propagationSection(StringBuilder sb, List<Fault> faults,
                                    PropagationResult result, int totalNodes) {
        sb.append("<h2>三、故障传播推演</h2>");
        if (faults.isEmpty() || result == null) {
            sb.append("<p class=\"dim\">当前没有激活的故障，本节只做结构性分析；注入故障后重新生成本报告即可得到量化结论。</p>");
            return;
        }
        sb.append("<div class=\"grid\">")
                .append(card(String.valueOf(faults.size()), "故障源"))
                .append(card(String.valueOf(result.affectedNodes().size()), "受影响节点"))
                .append(card(String.format("%.1f%%", result.impactRatio() * 100), "影响比例"))
                .append(card(String.valueOf(result.certainCount()), "判定必崩"))
                .append("</div>")
                .append("<p class=\"note\">").append(esc(result.summary())).append("</p>");

        sb.append("<table><thead><tr><th style=\"width:30px\">#</th><th>受影响节点</th>")
                .append("<th style=\"width:60px\">跳数</th><th style=\"width:70px\">强度</th>")
                .append("<th style=\"width:80px\">到达</th><th style=\"width:80px\">判定</th>")
                .append("<th>传播链路</th></tr></thead><tbody>");
        int i = 1;
        for (AffectedNode a : result.affectedNodes()) {
            sb.append("<tr><td>").append(i++).append("</td><td>").append(esc(a.nodeName())).append("</td><td>")
                    .append(a.distance()).append("</td><td>")
                    .append(String.format("%.2f", a.pathStrength())).append("</td><td>")
                    .append(a.arrivalMillis()).append(" ms</td><td>")
                    .append("<span class=\"").append(AffectedNode.CERTAIN.equals(a.impactClass()) ? "err" : "warn").append("\">")
                    .append(AffectedNode.CERTAIN.equals(a.impactClass()) ? "必崩" : "可能").append("</span></td><td class=\"dim\">")
                    .append(esc(a.path().stream().map(p -> p.nodeName()).collect(Collectors.joining(" → "))))
                    .append("</td></tr>");
        }
        sb.append("</tbody></table><p class=\"dim\">强度 = 沿路径边权累乘 × 容量余量放大 × 依赖冗余度折减；")
                .append("已计入重试放大、超时到达、熔断截断与降级吸收。</p>");
    }

    private void recoverySection(StringBuilder sb, Long projectId) {
        sb.append("<h2>四、恢复方案</h2>");
        RecoveryPlan plan = planMapper.selectOne(Wrappers.<RecoveryPlan>lambdaQuery()
                .eq(RecoveryPlan::getProjectId, projectId)
                .orderByDesc(RecoveryPlan::getId)
                .last("limit 1"));
        if (plan == null) {
            sb.append("<p class=\"dim\">还没有生成过恢复方案。在「恢复方案」面板生成一次后，这里会列出 Pareto 候选与推荐项。</p>");
            return;
        }
        sb.append("<p><b>推荐：</b>").append(esc(plan.getRecommendedName()))
                .append(" <span class=\"tag\">").append(esc(plan.getRecommendedType())).append("</span></p>")
                .append("<p class=\"note\">").append(esc(plan.getRecommendationReason())).append("</p>");

        List<RecoveryStrategy> strategies = strategyMapper.selectList(
                Wrappers.<RecoveryStrategy>lambdaQuery()
                        .eq(RecoveryStrategy::getPlanId, plan.getId())
                        .orderByDesc(RecoveryStrategy::getScore));
        if (strategies.isEmpty()) {
            return;
        }
        sb.append("<table><thead><tr><th>方案</th><th style=\"width:80px\">预计恢复</th>")
                .append("<th style=\"width:80px\">恢复后影响</th><th style=\"width:60px\">成本</th>")
                .append("<th style=\"width:60px\">风险</th><th style=\"width:60px\">得分</th>")
                .append("<th style=\"width:80px\">可用</th></tr></thead><tbody>");
        for (RecoveryStrategy s : strategies) {
            sb.append("<tr><td>").append(esc(s.getStrategyName())).append("</td><td>")
                    .append(s.getEstimatedRecoverySeconds() == null ? "—" : s.getEstimatedRecoverySeconds() + " s").append("</td><td>")
                    .append(s.getImpactAfterCount() == null ? "—" : s.getImpactAfterCount() + " 节点").append("</td><td>")
                    .append(esc(s.getCostLevel())).append("</td><td>")
                    .append(esc(s.getRiskLevel())).append("</td><td>")
                    .append(s.getScore() == null ? "—" : String.format("%.2f", s.getScore())).append("</td><td>")
                    .append(Boolean.FALSE.equals(s.getApplicable())
                            ? "<span class=\"dim\">不适用</span>"
                            : "<span class=\"ok\">可用</span>")
                    .append("</td></tr>");
        }
        sb.append("</tbody></table>");
    }

    private void aiSection(StringBuilder sb, Long projectId) {
        AiDiagnosis latest = aiMapper.selectOne(Wrappers.<AiDiagnosis>lambdaQuery()
                .eq(AiDiagnosis::getProjectId, projectId)
                .orderByDesc(AiDiagnosis::getId)
                .last("limit 1"));
        if (latest == null || latest.getContent() == null || latest.getContent().isBlank()) {
            return;
        }
        String source = latest.getSource() == null ? "" : latest.getSource();
        // 来源必须如实标注：规则兜底不能写成模型结论
        String modeText;
        String modeClass;
        if ("llm".equals(source)) {
            modeText = "模型诊断 · " + (latest.getModel() == null ? "未知模型" : latest.getModel());
            modeClass = "ok";
        } else if ("fallback".equals(source)) {
            modeText = "规则诊断（AI 服务已连接，未配置模型 Key）";
            modeClass = "warn";
        } else {
            modeText = "规则诊断（AI 服务不可达，本地兜底）";
            modeClass = "warn";
        }
        String reason = latest.getDegradedReason();
        sb.append("<h2>五、AI 辅助诊断（最近一次）</h2>")
                .append("<p class=\"dim\"><span class=\"tag ").append(modeClass).append("\">")
                .append(esc(modeText)).append("</span>")
                .append(" ｜ 耗时：").append(latest.getLatencyMs() == null ? "—" : latest.getLatencyMs() + " ms")
                .append(" ｜ 时间：").append(latest.getCreatedAt() == null ? "—" : latest.getCreatedAt().format(TIME))
                .append("</p>");
        if (reason != null && !reason.isBlank()) {
            sb.append("<p class=\"dim\">降级原因：").append(esc(reason)).append("</p>");
        }
        sb.append("<div class=\"note\" style=\"white-space:pre-wrap\">")
                .append(esc(latest.getContent())).append("</div>")
                .append("<p class=\"dim\">AI 输出基于上面的结构化推演结果生成，结论以数据为准，AI 段落仅作解释性补充。</p>");
    }

    private void conclusion(StringBuilder sb, ValidateResult validation, PropagationResult propagation) {
        sb.append("<h2>六、结论</h2><ul>")
                .append("<li>可运行性：")
                .append(validation.runnable() ? "装配满足 13 条校验规则，可直接部署" : "存在 " + validation.errorCount() + " 个阻断性错误，需先修复")
                .append("（评分 ").append(validation.score()).append("/100）。</li>");
        if (propagation != null && !propagation.affectedNodes().isEmpty()) {
            sb.append("<li>故障影响面：本次注入 ").append(propagation.faultSources().size())
                    .append(" 个故障源，波及 ").append(propagation.affectedNodes().size())
                    .append(" 个节点，其中必崩 ").append(propagation.certainCount())
                    .append(" 个；最大传播跳数 ")
                    .append(propagation.affectedNodes().stream().mapToInt(AffectedNode::distance).max().orElse(0))
                    .append(" 跳。</li>");
        }
        sb.append("<li>模型口径：影响强度随边权累乘衰减，重试放大、超时等待、熔断截断、降级吸收都参与计算；")
                .append("同一输入永远得到同一输出（无随机数）。</li></ul>")
                .append("<footer>本报告由 CloudMirror 自动生成，数据来源为当前工程快照；")
                .append("浏览器「打印 → 另存为 PDF」即可得到归档版本。</footer>");
    }

    // ---------- 工具 ----------

    private double xOf(Long nodeId, Map<Long, AssemblyNode> rawNodes) {
        AssemblyNode node = rawNodes.get(nodeId);
        return node == null || node.getPosX() == null ? 0 : node.getPosX();
    }

    private double yOf(Long nodeId, Map<Long, AssemblyNode> rawNodes) {
        AssemblyNode node = rawNodes.get(nodeId);
        return node == null || node.getPosY() == null ? 0 : node.getPosY();
    }

    private String card(String value, String label) {
        return "<div class=\"card\"><b>" + esc(value) + "</b><span>" + esc(label) + "</span></div>";
    }

    private String sevName(com.cloudmirror.service.rule.Severity s) {
        return switch (s) {
            case ERROR -> "<span class=\"err\">错误</span>";
            case WARN -> "<span class=\"warn\">警告</span>";
            case INFO -> "<span class=\"dim\">提示</span>";
        };
    }

    private String kindColor(String kind) {
        return switch (kind == null ? "" : kind) {
            case "host" -> "#4f8db3";
            case "vm" -> "#5b7fa8";
            case "k8s_cluster" -> "#5a8f9b";
            case "pod" -> "#4f9e8f";
            case "container" -> "#5a9a6f";
            case "service" -> "#b08a3e";
            case "middleware" -> "#a1667f";
            case "object_storage" -> "#b3763f";
            case "gateway" -> "#7d6fae";
            case "ingress" -> "#8f7bb0";
            default -> "#7c8794";
        };
    }

    private String clip(String raw, int max) {
        if (raw == null) {
            return "";
        }
        return raw.length() <= max ? raw : raw.substring(0, max - 1) + "…";
    }

    private String f(double v) {
        return String.format("%.1f", v);
    }

    private String esc(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}