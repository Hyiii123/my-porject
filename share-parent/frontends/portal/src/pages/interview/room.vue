<template>
  <div class="studio-room-root" :class="{ 'fullscreen-mode': isFullScreen }" v-loading="loading">
    <!-- ==================== 1. 书院白昼极简顶栏 ==================== -->
    <header class="studio-top-bar">
      <div class="top-left">
        <button type="button" class="top-back-btn" @click="handleBack">
          &larr; 返回大厅
        </button>
        <div class="session-ident">
          <span class="live-dot"></span>
          <span class="session-job">{{ sessionData.targetJob || '技术全真模拟面试' }}</span>
          <span v-if="sessionData.companyTarget" class="session-sep">·</span>
          <span v-if="sessionData.companyTarget" class="session-company">{{ sessionData.companyTarget }}</span>
        </div>
      </div>

      <!-- 极简三阶段进度轨 -->
      <nav class="stage-rail" aria-label="面试进度">
        <span class="stage-pill" :class="{ done: currentStage > 1, active: currentStage === 1 }">1 自我介绍</span>
        <span class="stage-sep">/</span>
        <span class="stage-pill" :class="{ done: currentStage > 2, active: currentStage === 2 }">2 基础八股</span>
        <span class="stage-sep">/</span>
        <span class="stage-pill" :class="{ active: currentStage === 3 }">
          3 项目深挖
          <span v-if="currentStage === 3" class="depth-inline">· {{ getDepthText(currentDepth) }}</span>
        </span>
      </nav>

      <div class="top-right">
        <span class="turn-timer-pill mono-num">
          Q {{ String(currentTurnNum).padStart(2, '0') }}/{{ String(sessionData.totalTurns || 20).padStart(2, '0') }}
          <span class="pill-divider">·</span>
          {{ formatTimer(timerSeconds) }}
        </span>
        <button
          type="button"
          class="top-ghost-btn"
          :title="isFullScreen ? '退出全屏' : '全屏专注'"
          @click="toggleFullScreen"
        >
          {{ isFullScreen ? '还原' : '全屏' }}
        </button>
        <button type="button" class="top-finish-btn" @click="handleFinishInterview">
          提前交卷
        </button>
      </div>
    </header>

    <!-- ==================== 2. 白昼画廊非对称双栏主舞台 ==================== -->
    <main class="studio-main">
      <!-- 左侧视觉栏：考官立绘 + 候选人监测 + 上轮评定 -->
      <aside class="studio-left-rail">
        <!-- 卡片 1：AI 主考官实时画框 -->
        <section class="rail-card interviewer-card" :class="{ 'is-speaking': isInterviewerSpeaking }">
          <div class="rail-card-head">
            <el-dropdown trigger="click" @command="handleSwitchPersona">
              <button type="button" class="persona-dropdown-btn">
                <span class="persona-dot" :class="{ speaking: isInterviewerSpeaking }"></span>
                <span class="persona-label">{{ currentPersonaMeta.name }}</span>
                <span class="caret">▾</span>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="taffy">永雏塔菲 · AI 互动主考官</el-dropdown-item>
                  <el-dropdown-item command="p7_architect">阿里 P7 资深架构师</el-dropdown-item>
                  <el-dropdown-item command="bytedance_tech">字节跳动技术专家</el-dropdown-item>
                  <el-dropdown-item command="gentle_hr">资深大厂 HRBP</el-dropdown-item>
                  <el-dropdown-item command="standard">大厂评审委员会</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>

            <span class="activity-chip" :class="aiActivityState">
              <template v-if="isBargeInActive">已插话打断</template>
              <template v-else-if="isInterviewerSpeaking">正在发问</template>
              <template v-else-if="aiActivityState === 'listening'">专注倾听</template>
              <template v-else-if="isGeminiThinking || isTaffyReplying">思考中</template>
              <template v-else>考官就绪</template>
            </span>
          </div>

          <!-- 考官立绘 / 矢量形象舞台 -->
          <div class="portrait-stage" @click="handleAvatarBoxClick">
            <!-- 形象 1：永雏塔菲（高清 WebP 动静切换） -->
            <div
              v-if="selectedPersonaStyle === 'taffy'"
              class="taffy-live-stage"
              :class="[aiActivityState, { 'is-speaking': isInterviewerSpeaking, 'is-interrupted': isBargeInActive }]"
              @mousemove="handleTaffyMouseMove"
              @mouseleave="handleTaffyMouseLeave"
            >
              <div class="taffy-model-wrapper" :style="taffyWrapperStyle">
                <img
                  :src="currentTaffySprite"
                  alt="永雏塔菲"
                  class="taffy-sprite-img"
                  fetchpriority="high"
                  decoding="async"
                  @load="handleTaffyPrimaryLoaded"
                  @error="handleTaffyImgError"
                />
              </div>

              <transition name="studio-fade">
                <div
                  v-if="audioAutoplayBlocked"
                  class="unmute-pill"
                  @click.stop="unlockAudioAndPlay"
                >
                  点击画面解锁考官语音播放
                </div>
              </transition>
            </div>

            <!-- 形象 2：其他专业考官极简徽章 -->
            <div v-else class="persona-emblem-stage">
              <div class="emblem-circle" :class="{ pulsing: isInterviewerSpeaking }">
                {{ currentPersonaMeta.name.slice(0, 2) }}
              </div>
              <div class="emblem-name">{{ currentPersonaMeta.name }}</div>
              <div class="emblem-sub">{{ isInterviewerSpeaking ? '正在语音发问' : '实时技术连线中' }}</div>
            </div>

            <!-- 底部精致声纹胶囊 -->
            <div class="portrait-voice-pill">
              <span class="eq-bars" :class="{ active: isInterviewerSpeaking }">
                <span></span><span></span><span></span>
              </span>
              <span>{{ isInterviewerSpeaking ? '语音播报中' : '实时语音同步' }}</span>
            </div>
          </div>

          <!-- 考官快捷控制条 -->
          <div class="portrait-foot-actions">
            <button
              type="button"
              class="subtle-pill-btn"
              :class="{ active: isInterviewerSpeaking }"
              @click="toggleTtsCurrentQuestion"
            >
              {{ isInterviewerSpeaking ? '暂停朗读' : '朗读考题' }}
            </button>
            <button
              v-if="selectedPersonaStyle === 'taffy'"
              type="button"
              class="subtle-pill-btn"
              @click="triggerMouthAnimationTest"
            >
              测试口型
            </button>
            <button
              type="button"
              class="subtle-pill-btn accent"
              @click="taffyChatVisible = true"
            >
              自由对谈
              <span v-if="hasUnreadTaffyMsg" class="unread-dot"></span>
            </button>
          </div>
        </section>

        <!-- 卡片 2：候选人摄像头与收音监测 -->
        <section class="rail-card candidate-card">
          <div class="candidate-row">
            <div class="candidate-pip">
              <video
                ref="candidateVideoRef"
                autoplay
                playsinline
                muted
                class="candidate-video-elem"
                :class="{ 'stream-hidden': !cameraActive, 'is-mirror': !isVirtualVideo }"
              ></video>
              <div v-if="!cameraActive" class="camera-off-mask">已关</div>
            </div>

            <div class="candidate-info">
              <div class="candidate-title-row">
                <span class="candidate-title">
                  候选人通道
                  <span class="cam-source-tag" :class="{ virtual: isVirtualVideo }">
                    {{ isVirtualVideo ? '虚拟' : '实景' }}
                  </span>
                </span>
                <span v-if="isRecording && candidateWpm > 0" class="wpm-badge mono-num">{{ candidateWpm }} 字/分</span>
              </div>
              <div class="candidate-sub">
                {{ isBargeInActive ? '已触发插话打断' : (isRecording ? '正在实时收音转写...' : (micActive ? (isVirtualAudio ? '虚拟音频通道 · 支持口述/输入' : '物理麦就绪 · 支持语音打断') : '麦克风已静音')) }}
              </div>
              <div class="candidate-controls">
                <button type="button" class="mini-toggle" :class="{ off: !cameraActive }" @click="toggleCamera">
                  {{ cameraActive ? '关镜头' : '开镜头' }}
                </button>
                <button type="button" class="mini-toggle" :class="{ off: !micActive }" @click="toggleMic">
                  {{ micActive ? '静音' : '开麦' }}
                </button>
                <button
                  v-if="isVirtualVideo"
                  type="button"
                  class="mini-toggle reconnect"
                  :disabled="reconnectingMedia"
                  @click="reconnectPhysicalCamera"
                >
                  {{ reconnectingMedia ? '连接中...' : '连真实镜头' }}
                </button>
                <div class="mini-vu-bars">
                  <span
                    v-for="i in 6"
                    :key="i"
                    class="mini-vu-bar"
                    :class="{ active: isRecording || audioEnergy > 10 }"
                    :style="{ height: Math.max(4, Math.min(16, getDynamicBarHeight(i) * 0.55)) + 'px' }"
                  ></span>
                </div>
              </div>
            </div>
          </div>
        </section>

        <!-- 卡片 3：上一轮考官即时评定（完成第1轮后出现） -->
        <section v-if="answeredTurns.length > 0" class="rail-card last-eval-card">
          <div class="last-eval-head">
            <span class="last-eval-label">上轮考官评定（第 {{ answeredTurns[answeredTurns.length - 1].turnNum }} 轮）</span>
            <span class="last-eval-score mono-num" v-if="answeredTurns[answeredTurns.length - 1].turnScore != null">
              {{ answeredTurns[answeredTurns.length - 1].turnScore }} 分
            </span>
          </div>
          <p class="last-eval-text">
            {{ answeredTurns[answeredTurns.length - 1].aiFeedback || '已记录本轮作答，进入下一轮考核。' }}
          </p>
          <button type="button" class="view-all-turns-link" @click="historyDrawerVisible = true">
            查看全部 {{ answeredTurnsCount }} 轮考情纪要 &rarr;
          </button>
        </section>
      </aside>

      <!-- 右侧核心工作区：超大阅读考题区 + 文本/语音/代码双模式作答 -->
      <section class="studio-workspace">
        <!-- 工作区顶栏：当前维度 + 模式切换 -->
        <header class="workspace-head">
          <div class="workspace-meta">
            <span class="stage-tag">第 {{ currentTurnNum }} 轮 · {{ getDepthText(currentDepth) }}</span>
            <span class="dim-text">{{ currentDimension }}</span>
          </div>

          <div class="mode-segmented">
            <button
              type="button"
              class="seg-btn"
              :class="{ active: answerMode === 'voice' }"
              @click="answerMode = 'voice'"
            >
              语音 / 文本作答
            </button>
            <button
              type="button"
              class="seg-btn"
              :class="{ active: answerMode === 'code' }"
              @click="answerMode = 'code'"
            >
              代码沙箱手撕
            </button>
          </div>
        </header>

        <!-- 核心考题正文区 -->
        <div class="question-block">
          <div class="question-text">
            {{ currentTurn?.question || '考题正在生成中，请稍候...' }}
          </div>

          <!-- 考题辅助工具条 -->
          <div class="question-tools">
            <el-dropdown trigger="click" @command="fetchSocraticHint">
              <el-button size="small" class="hint-trigger-btn" :loading="hintLoading">
                获取苏格拉底启发提示 ▾
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="1">Level 1 · 核心思路与选型启发</el-dropdown-item>
                  <el-dropdown-item command="2">Level 2 · 边界用例与异常防御</el-dropdown-item>
                  <el-dropdown-item command="3">Level 3 · 结构微调与复杂度优化</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>

            <button
              v-if="isInterviewerSpeaking"
              type="button"
              class="barge-inline-btn"
              @click="triggerManualBargeIn"
            >
              插话抢麦作答
            </button>

            <span v-if="showSubtitles && activeSubtitleText && isInterviewerSpeaking" class="live-sub-inline">
              {{ activeSubtitleSpeaker }}：{{ activeSubtitleText }}
            </span>
          </div>

          <!-- 苏格拉底启发展开条 -->
          <div v-if="currentHintText" class="socratic-hint-box">
            <div class="hint-box-head">
              <span>考官 Level {{ hintLevel }} 启发提示</span>
              <button type="button" class="hint-close-btn" @click="currentHintText = ''">&times;</button>
            </div>
            <div class="hint-box-body">{{ currentHintText }}</div>
          </div>
        </div>

        <!-- 主体输入区：模式 A（口述+直接键盘编辑） / 模式 B（代码沙箱） -->
        <div class="workspace-editor-area">
          <!-- 语音 / 文本模式 -->
          <div v-show="answerMode === 'voice'" class="text-answer-pane">
            <div class="answer-pane-head">
              <span class="pane-label">
                {{ isRecording ? '正在实时口述转写（也可直接键盘编辑）' : '你的作答内容（支持口述转写或直接输入，Ctrl + Enter 提交）' }}
              </span>
              <div class="pane-right-tools">
                <span class="char-count mono-num">{{ (currentAnswer || '').length }} 字</span>
                <button
                  v-if="currentAnswer"
                  type="button"
                  class="clear-draft-btn"
                  @click="handleClearSpeechAnswer"
                >
                  清空
                </button>
              </div>
            </div>

            <textarea
              v-model="currentAnswer"
              class="studio-answer-textarea"
              placeholder="点击下方「开始口述」语音回答，或直接在此输入你的结构化技术思路..."
              :disabled="submittingAnswer || isCompleted"
              @keydown.ctrl.enter.prevent="handleSubmitAnswer"
            ></textarea>

            <div v-if="isRecording && interimTranscript" class="interim-live-line">
              <span class="interim-dot"></span>
              <span>实时识别中：{{ interimTranscript }}</span>
            </div>
          </div>

          <!-- 代码沙箱模式 -->
          <div v-show="answerMode === 'code'" class="code-sandbox-pane">
            <div class="code-toolbar">
              <div class="lang-pills">
                <button
                  v-for="lang in ['java', 'python', 'javascript']"
                  :key="lang"
                  type="button"
                  class="lang-pill"
                  :class="{ active: liveCodeLang === lang }"
                  @click="liveCodeLang = lang; handleLiveLangChange(lang)"
                >
                  {{ lang === 'java' ? 'Java 17' : (lang === 'python' ? 'Python 3' : 'JavaScript') }}
                </button>
              </div>
              <div class="code-toolbar-right">
                <button type="button" class="code-sub-btn" @click="resetLiveCode">重置模板</button>
                <el-button size="small" class="code-run-btn" :loading="liveSandboxTesting" @click="testRunSandbox">
                  沙箱试跑
                </el-button>
              </div>
            </div>

            <textarea
              v-model="liveCode"
              class="studio-code-textarea"
              spellcheck="false"
              placeholder="在此编写核心算法或系统组件代码..."
            ></textarea>

            <div v-if="liveSandboxResult || liveSandboxTesting" class="sandbox-result-box">
              <div class="sandbox-res-head">
                <span>沙箱运行结果</span>
                <span v-if="liveSandboxResult" class="sandbox-status" :class="{ ok: liveSandboxResult.status === 'SUCCESS' }">
                  {{ liveSandboxResult.status }}
                  <template v-if="liveSandboxResult.executionTimeMs"> · {{ liveSandboxResult.executionTimeMs }}ms</template>
                </span>
              </div>
              <pre class="sandbox-pre"><code>{{ liveSandboxResult?.stdout || liveSandboxResult?.stderr || '沙箱执行中...' }}</code></pre>
            </div>
          </div>
        </div>

        <!-- 底部干净动作栏 -->
        <footer class="workspace-footer">
          <div class="footer-left-actions">
            <button
              v-if="answerMode === 'voice'"
              type="button"
              class="voice-record-btn"
              :class="{ recording: isRecording }"
              @click="isRecording ? stopSpeechRecordingOnly() : startSpeechRecording()"
            >
              <span class="rec-dot"></span>
              <span>{{ isRecording ? '暂停收音' : '开始口述' }}</span>
            </button>

            <button type="button" class="foot-util-btn" @click="taffyChatVisible = true">
              考官对谈
            </button>
            <button type="button" class="foot-util-btn" @click="historyDrawerVisible = true">
              考情纪要
              <span v-if="answeredTurnsCount > 0" class="count-pill mono-num">{{ answeredTurnsCount }}</span>
            </button>
            <button type="button" class="foot-util-btn" @click="geminiDialogVisible = true">
              语音与引擎
            </button>
          </div>

          <div class="footer-right-actions">
            <el-button
              v-if="answerMode === 'code'"
              type="primary"
              class="submit-primary-btn"
              :loading="submittingAnswer"
              :disabled="isCompleted"
              @click="handleInterviewCodeSubmit"
            >
              提交代码评测 &rarr;
            </el-button>
            <el-button
              v-else
              type="primary"
              class="submit-primary-btn"
              :loading="submittingAnswer"
              :disabled="isCompleted"
              @click="handleSubmitAnswer"
            >
              提交本轮回答 &rarr;
            </el-button>
          </div>
        </footer>
      </section>
    </main>

    <!-- ==================== 3. 往轮考情纪要抽屉（书院浅色） ==================== -->
    <el-drawer
      v-model="historyDrawerVisible"
      title="本场考情纪要与标杆复盘"
      direction="rtl"
      size="520px"
      class="studio-drawer"
    >
      <div class="history-drawer-content">
        <div v-if="answeredTurns.length === 0" class="empty-history">
          <p class="empty-history-text">完成第 1 轮作答后，系统将在此沉淀逐轮得分、考官诊断与大厂标杆范式。</p>
        </div>

        <div v-for="turn in answeredTurns" :key="turn.id" class="drawer-turn-card">
          <div class="turn-card-header">
            <div class="turn-meta">
              <span class="turn-num-tag mono-num">第 {{ turn.turnNum }} 轮</span>
              <span class="turn-depth-tag">{{ getDepthText(turn.depthLevel) }}</span>
              <span class="turn-dim">{{ turn.dimension || currentDimension }}</span>
            </div>
            <div class="turn-score-badge mono-num" v-if="turn.turnScore != null">
              <b :class="getScoreColor(turn.turnScore)">{{ turn.turnScore }} 分</b>
            </div>
          </div>

          <div class="drawer-qa-section">
            <div class="qa-row">
              <span class="qa-label">问</span>
              <div class="qa-text q">{{ turn.question }}</div>
            </div>
            <div class="qa-row">
              <span class="qa-label">答</span>
              <div class="qa-text a">{{ turn.userAnswer }}</div>
            </div>
          </div>

          <div v-if="turn.aiFeedback" class="drawer-feedback-box">
            <div class="fb-block">
              <div class="fb-title">考官诊断点评</div>
              <div class="fb-body">{{ turn.aiFeedback }}</div>
            </div>
            <div v-if="turn.standardReference" class="fb-block standard">
              <div class="fb-title">大厂标杆思路</div>
              <div class="fb-body">{{ turn.standardReference }}</div>
            </div>
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- ==================== 4. 语音与大模型引擎配置弹窗 ==================== -->
    <el-dialog
      v-model="geminiDialogVisible"
      title="语音合成与考官大脑引擎配置"
      width="600px"
      append-to-body
      class="studio-dialog"
    >
      <el-tabs v-model="activeEngineTab" class="studio-engine-tabs">
        <el-tab-pane label="考官语音 (TTS)" name="tts">
          <div class="gemini-config-form">
            <div class="tts-mode-selector">
              <el-radio-group v-model="ttsConfig.engine" size="small">
                <el-radio-button label="fish_audio">Fish Audio 云端原声</el-radio-button>
                <el-radio-button label="browser">浏览器自然语音（免配）</el-radio-button>
              </el-radio-group>
            </div>

            <div v-if="ttsConfig.engine === 'fish_audio'">
              <el-alert
                title="已预置“永雏塔菲”社区公开音色模型；留空 API Key 时自动静默回退至浏览器自然语音。"
                type="info"
                :closable="false"
                show-icon
                style="margin-bottom: 14px;"
              />
              <el-form label-width="110px" size="default">
                <el-form-item label="TTS 端点">
                  <el-input v-model="ttsConfig.fishEndpoint" placeholder="https://api.fish.audio/v1/tts" />
                </el-form-item>
                <el-form-item label="Fish API Key">
                  <el-input
                    v-model="ttsConfig.fishApiKey"
                    type="password"
                    show-password
                    placeholder="留空自动使用浏览器自然语音"
                  />
                </el-form-item>
                <el-form-item label="音色模型 ID">
                  <el-input v-model="ttsConfig.fishReferenceId" placeholder="55b28b196e1c4fff9a55cd32a46eff25" />
                </el-form-item>
                <el-form-item label="延迟策略">
                  <el-radio-group v-model="ttsConfig.fishLatency" size="small">
                    <el-radio label="balanced">均衡低时延</el-radio>
                    <el-radio label="normal">高保真音质</el-radio>
                  </el-radio-group>
                </el-form-item>
                <el-form-item label="试听检测">
                  <el-button type="primary" plain :loading="testingTts" @click="testFishAudioConnectivity">
                    试听原声合成
                  </el-button>
                  <span v-if="ttsTestResult" class="gemini-test-msg" :class="ttsTestResult.status">
                    {{ ttsTestResult.msg }}
                  </span>
                </el-form-item>
              </el-form>
            </div>

            <div v-else>
              <el-alert
                title="纯本地浏览器语音合成（优先调用微软晓晓自然女声），零网络延迟。"
                type="success"
                :closable="false"
                show-icon
                style="margin-bottom: 14px;"
              />
              <el-form label-width="110px" size="default">
                <el-form-item label="当前音色">
                  <el-input :model-value="ttsVoiceLabel" disabled />
                </el-form-item>
                <el-form-item label="试听">
                  <el-button type="primary" plain @click="previewXiaoxiaoVoice">
                    试听浏览器自然语音
                  </el-button>
                </el-form-item>
              </el-form>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="考官大脑引擎" name="llm">
          <div class="gemini-config-form">
            <el-alert
              title="已默认接入平台后端大模型（无需填写即可开箱对谈）；如需自定义 OpenAI 兼容网关可在此覆盖。"
              type="success"
              :closable="false"
              show-icon
              style="margin-bottom: 14px;"
            />
            <el-form label-width="100px" size="default">
              <el-form-item label="自定义端点">
                <el-input v-model="geminiConfig.endpoint" placeholder="留空默认走平台后端大模型" clearable />
              </el-form-item>
              <el-form-item label="自定义模型">
                <el-input v-model="geminiConfig.model" placeholder="留空使用平台默认模型" clearable />
              </el-form-item>
              <el-form-item label="访问令牌">
                <el-input v-model="geminiConfig.apiKey" type="password" show-password placeholder="留空自动使用后端安全托管 Key" clearable />
              </el-form-item>
              <el-form-item label="连通测试">
                <el-button type="primary" plain :loading="testingGemini" @click="testGeminiConnectivity">
                  测试连通性
                </el-button>
                <span v-if="geminiTestResult" class="gemini-test-msg" :class="geminiTestResult.status">
                  {{ geminiTestResult.msg }}
                </span>
              </el-form-item>
            </el-form>
          </div>
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button @click="geminiDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveEngineConfig">保存配置</el-button>
      </template>
    </el-dialog>

    <!-- 文本微调弹窗（保留兼容） -->
    <el-dialog v-model="editDialogVisible" title="作答文本微调" width="520px" append-to-body>
      <el-input v-model="currentAnswer" type="textarea" :rows="5" resize="none" placeholder="微调您的作答内容..." />
      <template #footer>
        <el-button @click="editDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- ==================== 5. 考官自由对谈抽屉（书院浅色） ==================== -->
    <el-drawer
      v-model="taffyChatVisible"
      title="考官实时自由对谈"
      size="440px"
      direction="rtl"
      class="studio-drawer"
      :destroy-on-close="false"
    >
      <div class="taffy-chat-container">
        <div class="taffy-profile-card">
          <img src="/avatar/taffy/v2/taffy_idle.webp" class="profile-avatar" loading="lazy" alt="永雏塔菲" />
          <div class="profile-info">
            <div class="profile-name">
              <span>永雏塔菲</span>
              <span class="role-tag">AI 主考官</span>
            </div>
            <div class="profile-desc">
              已接入平台后端大模型 · 实时同步当前考题与考核维度
            </div>
          </div>
        </div>

        <div class="quick-chips-wrapper">
          <span class="chip-item" @click="sendQuickPrompt('考官好！能不能给我一点解题思路启发呀？')">思路启发</span>
          <span class="chip-item" @click="sendQuickPrompt('这道题在生产环境有哪些常见的高并发和边界坑点？')">边界排查</span>
          <span class="chip-item" @click="sendQuickPrompt('我刚才的回答怎么样？还有哪些可以加强的点？')">评价刚才回答</span>
          <span class="chip-item" @click="sendQuickPrompt('请针对当前技术栈，向我发起一个更有深度的架构追问！')">深度追问</span>
        </div>

        <div class="chat-messages-box" ref="chatScrollRef">
          <div v-for="(msg, idx) in taffyChatMessages" :key="idx" class="chat-msg-row" :class="msg.role">
            <div class="msg-avatar">
              <img v-if="msg.role === 'taffy'" src="/avatar/taffy/v2/taffy_idle.webp" loading="lazy" />
              <span v-else>我</span>
            </div>
            <div class="msg-bubble-wrap">
              <div class="msg-sender">{{ msg.role === 'taffy' ? '永雏塔菲' : '候选人' }}</div>
              <div class="msg-text">{{ msg.content }}</div>
              <div v-if="msg.role === 'taffy'" class="msg-actions">
                <button type="button" class="msg-speak-link" @click="speakQuestionText(msg.content)">朗读此条</button>
              </div>
            </div>
          </div>

          <div v-if="isTaffyReplying" class="chat-msg-row taffy replying">
            <div class="msg-avatar">
              <img src="/avatar/taffy/v2/taffy_idle.webp" loading="lazy" />
            </div>
            <div class="msg-bubble-wrap">
              <div class="msg-sender">永雏塔菲</div>
              <div class="msg-text">正在组织回复...</div>
            </div>
          </div>
        </div>

        <div class="chat-input-area">
          <el-input
            v-model="taffyInputText"
            type="textarea"
            :rows="2"
            placeholder="向考官追问或请求思路启发，按 Enter 发送..."
            @keydown.enter.prevent="handleSendTaffyMessage"
            :disabled="isTaffyReplying"
          />
          <div class="input-actions-bar">
            <span class="input-hint">Enter 发送</span>
            <div class="btn-group">
              <el-button
                size="small"
                :type="isTaffyVoiceListening ? 'danger' : 'default'"
                @click="toggleTaffyChatVoice"
              >
                {{ isTaffyVoiceListening ? '停止语音' : '语音提问' }}
              </el-button>
              <el-button
                type="primary"
                size="small"
                :loading="isTaffyReplying"
                @click="handleSendTaffyMessage"
              >
                发送
              </el-button>
            </div>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getInterviewDetail,
  submitInterviewAnswer,
  submitInterviewCode,
  runInterviewSandbox,
  getInterviewHint,
  chatWithTaffy,
  finishInterview
} from '@/api/interview.js'
import { createVirtualCameraStream } from '@/utils/virtualCamera.js'
import {
  acquireCandidateMedia,
  attachStreamToVideo,
  stopMediaStream,
  STORAGE_KEYS
} from '@/utils/mediaDevices.js'

const route = useRoute()
const router = useRouter()
const sessionId = route.params.id

const loading = ref(true)
const submittingAnswer = ref(false)
const finishing = ref(false)
const historyDrawerVisible = ref(false)
const editDialogVisible = ref(false)

const sessionData = ref({
  turns: []
})

const currentAnswer = ref('')

// ==================== 音视频考场与全双工打断逻辑 ====================
const timerSeconds = ref(0)
let timerInterval = null
let virtualAudioInterval = null

const candidateVideoRef = ref(null)
const cameraActive = ref(true)
const micActive = ref(true)
const isVirtualVideo = ref(false)
const isVirtualAudio = ref(false)
const reconnectingMedia = ref(false)
let candidateStream = null
let virtualVideoStream = null
let candidateAudioCtx = null
let candidateAnalyser = null
let animFrameId = null
const audioEnergy = ref(0)
const fftFrequencyBars = ref([4, 4, 4, 4, 4, 4, 4, 4])
const isBargeInActive = ref(false)
const candidateWpm = ref(0)
let consecutiveSpeechFrames = 0
let bargeInResetTimeout = null
let speechStartTime = 0

const isInterviewerSpeaking = ref(false)
let currentUtterance = null
let ttsHeartbeatInterval = null

const isRecording = ref(false)
let speechRecognitionInstance = null
const interimTranscript = ref('')


const hasNotifiedMicOn = ref(false)

const showNotice = (msg, type = 'info') => {
  ElMessage({
    message: msg,
    type,
    grouping: true,
    duration: 2200
  })
}



// ==================== 腾讯会议 & 永雏塔菲 & Gemini 3.8 Flash 配置 ====================
const selectedPersonaStyle = ref('taffy')
const taffyMouthShape = ref('closed') // 'closed' | 'half' | 'open' | 'o'
let taffyLipSyncInterval = null

// 永雏塔菲实时自然对谈与情绪系统
const taffyChatVisible = ref(false)
const taffyInputText = ref('')
const isTaffyReplying = ref(false)
const taffyMood = ref('idle') // 'idle' | 'cheer' | 'active'
const taffyBlinkState = ref(false)
let idleBlinkTimer = null

const startIdleBlinkLoop = () => {
  if (idleBlinkTimer) clearInterval(idleBlinkTimer)
  idleBlinkTimer = setInterval(() => {
    if (!isInterviewerSpeaking.value && !isBargeInActive.value && taffyMood.value === 'idle') {
      if (Math.random() < 0.45) {
        taffyBlinkState.value = true
        setTimeout(() => {
          taffyBlinkState.value = false
        }, 180)
      }
    }
  }, 3600)
}
const currentSpeechText = ref('')
const audioAutoplayBlocked = ref(false)
const chatScrollRef = ref(null)
const hasUnreadTaffyMsg = ref(false)

const taffyChatMessages = ref([
  {
    role: 'taffy',
    content: '你好呀！我是你的二次元主考官永雏塔菲喵~ 今天的技术面试可不要紧张哦，遇到思路卡壳随时找塔菲交流，我会用最硬核的技术带你攻克难关的！'
  }
])

const activeSubtitleSpeaker = computed(() => {
  if (isInterviewerSpeaking.value || isTaffyReplying.value) {
    return '🎀 考官永雏塔菲:'
  }
  if (isRecording.value) {
    return '🧑‍💻 候选人 (我):'
  }
  return ''
})

const activeSubtitleText = computed(() => {
  if (isInterviewerSpeaking.value && currentSpeechText.value) {
    return currentSpeechText.value
  }
  if (isRecording.value && (interimTranscript.value || currentAnswer.value)) {
    return interimTranscript.value || currentAnswer.value.slice(-60)
  }
  return ''
})

// 按优先级无阻塞预解码辅助状态立绘：首屏仅拉取 42KB taffy_idle.webp，加载完成后再顺序解码说话/眨眼/欢呼 WebP，杜绝多图抢带宽与半截扫描闪烁
const TAFFY_SPRITES = {
  idle: '/avatar/taffy/v2/taffy_idle.webp',
  speaking: '/avatar/taffy/v2/taffy_speaking.webp?v=20261224',
  active: '/avatar/taffy/v2/taffy_active.webp',
  cheer: '/avatar/taffy/v2/taffy_cheer.webp',
}
const taffyReady = reactive({ speaking: false, active: false, cheer: false })
let taffyPreloadStarted = false

const preloadOneSprite = (url) => new Promise((resolve) => {
  const img = new Image()
  img.decoding = 'async'
  img.onload = () => {
    if (typeof img.decode === 'function') {
      img.decode().catch(() => {}).finally(() => resolve(true))
    } else {
      resolve(true)
    }
  }
  img.onerror = () => resolve(false)
  img.src = url
})

const handleTaffyPrimaryLoaded = async () => {
  if (taffyPreloadStarted) return
  taffyPreloadStarted = true
  // 1. 最优先预解码说话动图 (171KB WebP，较原 938KB GIF 缩小 5.5x)
  if (await preloadOneSprite(TAFFY_SPRITES.speaking)) {
    taffyReady.speaking = true
  }
  // 2. 再后台轻量加载眨眼与欢呼静态 WebP (~40KB)
  if (await preloadOneSprite(TAFFY_SPRITES.active)) {
    taffyReady.active = true
  }
  if (await preloadOneSprite(TAFFY_SPRITES.cheer)) {
    taffyReady.cheer = true
  }
}

// 永雏塔菲单一主响应式立绘源：仅在对应状态图已在显存解码就绪时切换，未就绪时平滑保持首屏已就绪待机图，零卡顿零半截切图
const currentTaffySprite = computed(() => {
  // 1. 全双工抢麦打断态
  if (isBargeInActive.value && taffyReady.active) {
    return TAFFY_SPRITES.active
  }
  // 2. 情绪状态（学员交卷鼓励 / Gemini 赞许欢呼）
  if ((submittingAnswer.value || taffyMood.value === 'cheer') && taffyReady.cheer) {
    return TAFFY_SPRITES.cheer
  }
  // 3. 考官说话发音中：使用高压缩透明 WebP 动图，未解码完前平滑保持待机图+头部律动
  if (isInterviewerSpeaking.value && taffyReady.speaking) {
    return TAFFY_SPRITES.speaking
  }
  // 4. 主动调皮/眨眼态
  if ((taffyMood.value === 'active' || taffyBlinkState.value) && taffyReady.active) {
    return TAFFY_SPRITES.active
  }
  // 5. 待机静止默认态（42KB WebP 秒出）
  return TAFFY_SPRITES.idle
})

const stopTaffyLipSync = () => {
  if (taffyLipSyncInterval) {
    clearInterval(taffyLipSyncInterval)
    taffyLipSyncInterval = null
  }
  taffyMouthShape.value = 'closed'
}

const startTaffyLipSync = () => {
  stopTaffyLipSync()
  // 拟真动漫声优说话口型序列 (连续张合循环，100ms 一跳，流畅生动)：
  const sequence = ['half', 'open', 'half', 'o', 'open', 'half', 'open', 'o', 'half', 'closed']
  let idx = 0
  taffyMouthShape.value = sequence[0]
  taffyLipSyncInterval = setInterval(() => {
    if (!isInterviewerSpeaking.value) {
      stopTaffyLipSync()
      return
    }
    idx++
    taffyMouthShape.value = sequence[idx % sequence.length]
  }, 100)
}

const triggerMouthAnimationTest = () => {
  stopAllTts()
  const testText = '你好呀！我是你的主考官永雏塔菲，说话口型张合动画与实时语音测试一切正常喵~！'
  currentSpeechText.value = testText
  isInterviewerSpeaking.value = true
  startTaffyLipSync()

  if (speechDurationTimer) clearTimeout(speechDurationTimer)
  speechDurationTimer = setTimeout(() => {
    isInterviewerSpeaking.value = false
    stopTaffyLipSync()
  }, 5500)

  speakQuestionText(testText)
  ElMessage.success('✨ 正在播放永雏塔菲说话口型动效与原声语音测试')
}

const unlockAudioAndPlay = () => {
  audioAutoplayBlocked.value = false
  const textToSpeak = currentSpeechText.value || currentTurn.value?.question || '你好呀！我是你的主考官永雏塔菲！'
  speakBrowserSpeech(textToSpeak)
}

const mousePos = reactive({ x: 0, y: 0 })

const handleTaffyMouseMove = (e) => {
  const rect = e.currentTarget.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const x = (e.clientX - rect.left) / rect.width - 0.5
  const y = (e.clientY - rect.top) / rect.height - 0.5
  mousePos.x = x * 2
  mousePos.y = y * 2
}

const handleTaffyMouseLeave = () => {
  mousePos.x = 0
  mousePos.y = 0
}

const taffyWrapperStyle = computed(() => {
  if (isInterviewerSpeaking.value || isBargeInActive.value) {
    return {}
  }
  const degX = (mousePos.x * 2.5).toFixed(1)
  const degY = (-mousePos.y * 1.8).toFixed(1)
  const transX = (mousePos.x * 4).toFixed(1)
  const transY = (mousePos.y * 3).toFixed(1)
  return {
    transform: `perspective(600px) rotateY(${degX}deg) rotateX(${degY}deg) translate(${transX}px, ${transY}px)`
  }
})

const handleAvatarBoxClick = () => {
  if (audioAutoplayBlocked.value) {
    unlockAudioAndPlay()
  } else if (!isInterviewerSpeaking.value) {
    const easterEggs = [
      '干嘛戳塔菲呀喵~ 快快专注面试，塔菲在认真考核你呢！',
      '哼哼，本考官可不是随便让人戳的哦~ 遇到难题尽管在右侧对谈找我喵！',
      '诶嘿~ 别紧张嘛，喝口水深呼吸，塔菲相信你的技术实力喵！'
    ]
    const randomEgg = easterEggs[Math.floor(Math.random() * easterEggs.length)]
    taffyMood.value = 'active'
    setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 2800)
    currentSpeechText.value = randomEgg
    speakQuestionText(randomEgg)
  }
}

const sendQuickPrompt = (prompt) => {
  talkToTaffy(prompt)
}

const isTaffyVoiceListening = ref(false)
let taffySpeechRec = null

const toggleTaffyChatVoice = () => {
  if (isTaffyVoiceListening.value) {
    if (taffySpeechRec) {
      try { taffySpeechRec.stop() } catch (e) {}
    }
    isTaffyVoiceListening.value = false
    return
  }

  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SpeechRecognition) {
    ElMessage.warning('当前浏览器暂未支持语音识别，请直接键入文本交流')
    return
  }

  try {
    const rec = new SpeechRecognition()
    rec.lang = 'zh-CN'
    rec.continuous = false
    rec.interimResults = true

    rec.onstart = () => {
      isTaffyVoiceListening.value = true
      ElMessage.info('🎙️ 塔菲正在听你说话，请讲...')
    }

    rec.onresult = (e) => {
      let interim = ''
      for (let i = e.resultIndex; i < e.results.length; i++) {
        if (e.results[i].isFinal) {
          taffyInputText.value = (taffyInputText.value + e.results[i][0].transcript).trim()
        } else {
          interim += e.results[i][0].transcript
        }
      }
    }

    rec.onend = () => {
      isTaffyVoiceListening.value = false
      if (taffyInputText.value && taffyInputText.value.trim()) {
        handleSendTaffyMessage()
      }
    }

    rec.onerror = (e) => {
      console.warn('塔菲对谈语音识别异常:', e)
      isTaffyVoiceListening.value = false
    }

    taffySpeechRec = rec
    rec.start()
  } catch (err) {
    console.warn('启动语音识别失败:', err)
    isTaffyVoiceListening.value = false
  }
}

const handleSendTaffyMessage = () => {
  if (!taffyInputText.value || !taffyInputText.value.trim() || isTaffyReplying.value) return
  const text = taffyInputText.value
  taffyInputText.value = ''
  talkToTaffy(text)
}

const talkToTaffy = async (userPrompt) => {
  if (!userPrompt || !userPrompt.trim() || isTaffyReplying.value) return
  const cleanPrompt = userPrompt.trim()
  taffyChatMessages.value.push({
    role: 'candidate',
    content: cleanPrompt
  })
  isTaffyReplying.value = true

  await nextTick()
  if (chatScrollRef.value) {
    chatScrollRef.value.scrollTop = chatScrollRef.value.scrollHeight
  }

  const sysPrompt = `你现在是B站知名虚拟主播“永雏塔菲”，在本次在线教育技术面试中担任AI二次元主考官。
当前面试上下文：
- 当前考题：${currentTurn.value?.question || '暂无'}
- 当前考核维度：${currentDimension.value}

你的性格特点与互动准则：
1. 萌系、机智、傲娇，口语化，略带一点点毒舌与俏皮，喜欢在句尾加口癖“喵~”、“喵！”、“诶嘿~”。
2. 虽然是二次元主播，但你拥有大厂资深架构师级技术底蕴（Java、微服务、高并发、算法与分布式系统）。
3. 说话风格简洁口语化，适合即时语音朗读（每次回答严格控制在1~3句话，30~80字以内，绝对不要输出Markdown多级标题、长列表或冗长代码块）。
4. 可以在回答开头附带情绪标签以驱动立绘：[CHEER]（赞许鼓励/开心）、[SURPRISED]（惊讶/质疑）、[THINK]（严肃思考）。`

  const messagesPayload = [
    { role: 'system', content: sysPrompt },
    ...taffyChatMessages.value.slice(-6).map(m => ({
      role: m.role === 'taffy' ? 'assistant' : 'user',
      content: m.content
    }))
  ]

  const hasCustomGateway = Boolean(
    geminiConfig.endpoint &&
    geminiConfig.endpoint.trim() &&
    geminiConfig.endpoint.trim() !== 'http://127.0.0.1:8317/v1' &&
    geminiConfig.apiKey &&
    geminiConfig.apiKey.trim() &&
    geminiConfig.apiKey.trim() !== '123456'
  )

  const applyTaffyMood = (mood) => {
    if (mood === 'cheer') {
      taffyMood.value = 'cheer'
      setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
    } else if (mood === 'active') {
      taffyMood.value = 'active'
      setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
    }
  }

  try {
    let reply = ''
    if (hasCustomGateway) {
      const endpoint = geminiConfig.endpoint.trim().replace(/\/+$/, '') + '/chat/completions'
      const controller = new AbortController()
      const timeoutId = setTimeout(() => controller.abort(), 35000)
      const resp = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${geminiConfig.apiKey.trim()}`
        },
        body: JSON.stringify({
          model: geminiConfig.model || 'gemini-3.8-flash-high',
          messages: messagesPayload,
          max_tokens: 160,
          temperature: 0.7
        }),
        signal: controller.signal
      })
      clearTimeout(timeoutId)
      if (!resp.ok) {
        throw new Error(`自定义网关 HTTP ${resp.status}`)
      }
      const data = await resp.json()
      reply = data.choices?.[0]?.message?.content || ''
    } else {
      const res = await chatWithTaffy({
        sessionId: Number(sessionId || sessionData.value?.id) || null,
        message: cleanPrompt,
        currentQuestion: currentTurn.value?.question || '',
        currentDimension: currentDimension.value || '',
        history: taffyChatMessages.value.slice(-7, -1).map(m => ({
          role: m.role === 'taffy' ? 'taffy' : 'candidate',
          content: m.content
        }))
      })
      const payload = res?.data || res || {}
      reply = payload.reply || ''
      if (payload.mood) {
        applyTaffyMood(payload.mood)
      }
    }

    if (!reply) {
      reply = '塔菲走神了喵，请再说一遍吧~'
    }

    // 解析自定义网关可能返回的情绪标签
    if (reply.includes('[CHEER]')) {
      applyTaffyMood('cheer')
      reply = reply.replace(/\[CHEER\]/g, '').trim()
    } else if (reply.includes('[SURPRISED]')) {
      applyTaffyMood('active')
      reply = reply.replace(/\[SURPRISED\]/g, '').trim()
    } else if (reply.includes('[THINK]')) {
      reply = reply.replace(/\[THINK\]/g, '').trim()
    }

    taffyChatMessages.value.push({
      role: 'taffy',
      content: reply
    })

    currentSpeechText.value = reply
    speakQuestionText(reply)
  } catch (err) {
    console.warn('AI 实时对谈异常，启用塔菲智能人格引擎:', err)
    let fallbackReply = '本考官听清楚啦！这道题关键在于时空复杂度的权衡，不妨先从哈希表缓存或者双指针想一想喵~'
    const qLower = cleanPrompt.toLowerCase()
    if (qLower.includes('夸') || qLower.includes('棒') || qLower.includes('怎么样')) {
      taffyMood.value = 'cheer'
      setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
      fallbackReply = '哇！刚才这一段答得逻辑清晰、架构层次分明，本考官听得超级带劲喵~！继续保持，大厂Offer手到擒来喵！'
    } else if (qLower.includes('介绍') || qLower.includes('谁')) {
      taffyMood.value = 'cheer'
      setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
      fallbackReply = '哼哼~ 听好啦！我是B站超人气二次元主播永雏塔菲喵！今天担任智问学伴特约AI考官，虽然我很萌，但技术深挖可是货真价实的哦~'
    } else if (qLower.includes('猫') || qLower.includes('叫') || qLower.includes('唱')) {
      taffyMood.value = 'active'
      setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
      fallbackReply = '喵呜~！笨蛋！这可是在严肃的技术面试呀，居然让主考官学猫叫！不过看在你这么可爱的份上就原谅你啦，快快集中精神答题喵！'
    } else if (qLower.includes('放水') || qLower.includes('手下留情')) {
      taffyMood.value = 'active'
      setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
      fallbackReply = '想让塔菲放水？门都没有喵！本考官可是出了名的原则坚定~ 拿出你的真正技术实力来征服我吧！'
    } else if (qLower.includes('茶') || qLower.includes('水') || qLower.includes('歇') || qLower.includes('累') || qLower.includes('休息')) {
      taffyMood.value = 'cheer'
      setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
      fallbackReply = '没问题喵~ 连续技术深挖确实消耗脑力，深呼吸喝口水，休息30秒咱们再继续火力全开！'
    } else if (qLower.includes('边界') || qLower.includes('坑') || qLower.includes('并发')) {
      fallbackReply = '注意高并发穿透、空指针、整数溢出与分布式死锁！如果上游网络瞬时重试，你的接口能保证绝对幂等吗喵？'
    } else if (qLower.includes('追问') || qLower.includes('挑战') || qLower.includes('刁钻')) {
      fallbackReply = '哼哼，既然你主动求虐，那接招吧：如果当前单表数据量突增至3亿，且要求P99延迟低于15ms，你会如何设计二级缓存和分库分表策略喵？'
    } else if (qLower.includes('思路') || qLower.includes('提示') || qLower.includes('启发')) {
      fallbackReply = '嘿嘿，提示来咯！先从数据结构的边界特征切入，看看有没有重复计算可以被哈希表或滑动窗口消除，理清主脉络喵~'
    }

    taffyChatMessages.value.push({
      role: 'taffy',
      content: fallbackReply
    })
    currentSpeechText.value = fallbackReply
    speakQuestionText(fallbackReply)
  } finally {
    isTaffyReplying.value = false
    await nextTick()
    if (chatScrollRef.value) {
      chatScrollRef.value.scrollTop = chatScrollRef.value.scrollHeight
    }
  }
}



const handleTaffyImgError = (e) => {
  console.warn('塔菲立绘加载兜底:', e)
  if (e.target) {
    if (!e.target.dataset.retried) {
      e.target.dataset.retried = '1'
      e.target.src = '/avatar/taffy/v2/taffy_idle.webp'
    } else if (e.target.dataset.retried === '1') {
      e.target.dataset.retried = '2'
      e.target.src = '/avatar/taffy/v2/taffy_idle.png'
    }
  }
}

// 'taffy' | 'p7_architect' | 'bytedance_tech' | 'gentle_hr'
const viewLayout = ref('gallery') // 'gallery' | 'speaker'
const isFullScreen = ref(false)
const showSubtitles = ref(true)

const geminiDialogVisible = ref(false)
const activeEngineTab = ref('tts')
const geminiConfig = reactive({
  endpoint: '',
  model: '',
  apiKey: ''
})
const isGeminiThinking = ref(false)
const testingGemini = ref(false)
const geminiTestResult = ref(null)

const ttsConfig = reactive({
  engine: 'fish_audio', // 'fish_audio' | 'browser'
  fishEndpoint: 'https://api.fish.audio/v1/tts',
  fishApiKey: '',
  fishReferenceId: '55b28b196e1c4fff9a55cd32a46eff25', // 永雏塔菲标准模型ID
  fishLatency: 'balanced'
})
const testingTts = ref(false)
const ttsTestResult = ref(null)
let currentAudioElement = null
let currentAudioAbortController = null

const copyMeetingLink = () => {
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText('952-841-306')
  }
  ElMessage.success('已复制腾讯会议号：952-841-306')
}

const toggleFullScreen = () => {
  if (!document.fullscreenElement) {
    document.documentElement.requestFullscreen().then(() => {
      isFullScreen.value = true
    }).catch(() => {
      isFullScreen.value = !isFullScreen.value
    })
  } else {
    if (document.exitFullscreen) {
      document.exitFullscreen().then(() => {
        isFullScreen.value = false
      })
    }
  }
}

const handleSwitchPersona = (style) => {
  selectedPersonaStyle.value = style
  sessionData.value.interviewerStyle = style
  ElMessage.success(`已切换主考官形象：${currentPersonaMeta.value.name}`)
}

const triggerManualBargeIn = () => {
  if (isInterviewerSpeaking.value) {
    handleBargeInInterrupt()
  } else {
    ElMessage.info('考官当前未发音，您可直接开始作答')
    if (!isRecording.value) {
      startSpeechRecording()
    }
  }
}

const toggleAnswerMode = () => {
  answerMode.value = answerMode.value === 'code' ? 'voice' : 'code'
  ElMessage.info(answerMode.value === 'code' ? '已开启屏幕共享 · 算法代码手撕模式' : '已返回双人全屏对谈模式')
}

const toggleSpeechRecording = () => {
  if (isRecording.value) {
    stopAndSubmitSpeechAnswer()
  } else {
    startSpeechRecording()
  }
}

const testGeminiConnectivity = async () => {
  testingGemini.value = true
  geminiTestResult.value = null
  const startTime = Date.now()
  try {
    const customUrl = (geminiConfig.endpoint || '').trim()
    const customKey = (geminiConfig.apiKey || '').trim()
    if (customUrl && customUrl !== 'http://127.0.0.1:8317/v1' && customKey && customKey !== '123456') {
      const url = (customUrl.endsWith('/') ? customUrl.slice(0, -1) : customUrl) + '/chat/completions'
      const resp = await fetch(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${customKey}`
        },
        body: JSON.stringify({
          model: geminiConfig.model || 'gemini-3.8-flash-high',
          messages: [{ role: 'user', content: '测试连接' }],
          max_tokens: 15
        })
      })
      const data = await resp.json()
      const elapsed = Date.now() - startTime
      if (resp.ok && data.choices && data.choices[0]) {
        geminiTestResult.value = {
          status: 'success',
          msg: `✅ 自定义网关连通极佳！时延 ${elapsed}ms · 回复: “${data.choices[0].message.content.trim()}”`
        }
      } else {
        geminiTestResult.value = {
          status: 'error',
          msg: `❌ 调用异常: ${data.error?.message || resp.statusText}`
        }
      }
    } else {
      const res = await chatWithTaffy({
        sessionId: Number(sessionId || sessionData.value?.id) || null,
        message: '你好，测试一下连接状态'
      })
      const payload = res?.data || res || {}
      const elapsed = Date.now() - startTime
      geminiTestResult.value = {
        status: payload.source === 'ai' ? 'success' : 'warning',
        msg: payload.source === 'ai'
          ? `✅ 平台后端大模型连通正常！时延 ${elapsed}ms · 回复: “${(payload.reply || '').slice(0, 32)}”`
          : `⚠️ 当前触发本地人格兜底 (${elapsed}ms)`
      }
    }
  } catch (err) {
    geminiTestResult.value = {
      status: 'error',
      msg: `❌ 网络连接失败: ${err.message}`
    }
  } finally {
    testingGemini.value = false
  }
}

const saveEngineConfig = () => {
  localStorage.setItem('interview_gemini_config', JSON.stringify(geminiConfig))
  localStorage.setItem('interview_tts_config', JSON.stringify(ttsConfig))
  geminiDialogVisible.value = false
  ElMessage.success('考官大脑与永雏塔菲原声配置已保存生效')
}
const saveGeminiConfig = saveEngineConfig

const testFishAudioConnectivity = async () => {
  testingTts.value = true
  ttsTestResult.value = null
  const sampleText = '你好呀！我是你的主考官永雏塔菲，请做好准备，我们即将进入技术深挖。'

  if (!ttsConfig.fishApiKey || !ttsConfig.fishApiKey.trim()) {
    ttsTestResult.value = {
      status: 'warning',
      msg: '⚠️ 未填入 Fish Audio Key，已为您演示浏览器二次元升调少女音'
    }
    testingTts.value = false
    previewXiaoxiaoVoice()
    return
  }

  const startTime = Date.now()
  try {
    const endpoint = ttsConfig.fishEndpoint || 'https://api.fish.audio/v1/tts'
    const resp = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${ttsConfig.fishApiKey.trim()}`
      },
      body: JSON.stringify({
        text: sampleText,
        reference_id: ttsConfig.fishReferenceId || '55b28b196e1c4fff9a55cd32a46eff25',
        format: 'mp3',
        latency: ttsConfig.fishLatency || 'balanced'
      })
    })

    if (!resp.ok) {
      const errText = await resp.text()
      throw new Error(`HTTP ${resp.status}: ${errText.slice(0, 100)}`)
    }

    const elapsed = Date.now() - startTime
    const blob = await resp.blob()
    const url = URL.createObjectURL(blob)
    stopAllTts()
    const audio = new Audio(url)
    currentAudioElement = audio
    audio.onended = () => {
      isInterviewerSpeaking.value = false
      URL.revokeObjectURL(url)
      currentAudioElement = null
    }
    audio.onerror = () => {
      isInterviewerSpeaking.value = false
      URL.revokeObjectURL(url)
      currentAudioElement = null
    }
    await audio.play()
    isInterviewerSpeaking.value = true

    ttsTestResult.value = {
      status: 'success',
      msg: `✅ 塔菲音色试听成功！云端时延 ${elapsed}ms · 正在播放原声`
    }
  } catch (err) {
    ttsTestResult.value = {
      status: 'error',
      msg: `❌ 合成失败: ${err.message}`
    }
  } finally {
    testingTts.value = false
  }
}

const interviewerRoleLabel = computed(() => {
  return `主考官连线 · ${currentPersonaMeta.value.name}`
})

const currentPersonaMeta = computed(() => {
  const style = selectedPersonaStyle.value || sessionData.value?.interviewerStyle || 'taffy'
  if (style === 'taffy') {
    return { icon: '🎀', name: '永雏塔菲 (二次元AI主考官)' }
  }
  if (style === 'bytedance_tech') {
    return { icon: '💻', name: '字节跳动技术专家' }
  }
  if (style === 'gentle_hr') {
    return { icon: '🤝', name: '资深大厂 HRBP' }
  }
  if (style === 'standard') {
    return { icon: '⚖️', name: '大厂评审委员会' }
  }
  return { icon: '⚡', name: '阿里 P7 资深架构师' }
})

// ==================== 手撕代码与沙箱评测逻辑 ====================
const answerMode = ref('voice') // 'voice' | 'code'

const liveCodeLang = ref('java')
const liveSandboxTesting = ref(false)
const liveSandboxResult = ref(null)
const hintLoading = ref(false)
const currentHintText = ref('')
const hintLevel = ref(1)

const interviewCodeTemplates = {
  java: `public class Solution {\n    public static void main(String[] args) {\n        // 编写解题逻辑与测试用例\n        System.out.println("Solution initialized");\n    }\n}`,
  python: `def solve():\n    # 编写解题逻辑与测试用例\n    print("Solution initialized")\n\nif __name__ == "__main__":\n    solve()`,
  javascript: `function solve() {\n    // 编写解题逻辑与测试用例\n    console.log("Solution initialized");\n}\nsolve();`
}

const liveCode = ref(interviewCodeTemplates.java)

const handleLiveLangChange = (lang) => {
  if (interviewCodeTemplates[lang]) {
    liveCode.value = interviewCodeTemplates[lang]
  }
}

const resetLiveCode = () => {
  const tpl = interviewCodeTemplates[liveCodeLang.value]
  if (tpl) liveCode.value = tpl
  ElMessage.info('已重置为基础代码骨架模板')
}

const fetchSocraticHint = async (cmd) => {
  const lvl = Number(cmd) || 1
  hintLevel.value = lvl
  hintLoading.value = true
  try {
    const res = await getInterviewHint({
      sessionId: sessionId || sessionData.value?.id,
      turnId: currentTurn.value?.id,
      hintLevel: lvl,
      currentCode: (liveCode.value && liveCode.value.trim()) ? liveCode.value : (currentAnswer.value || '')
    })
    const payload = res.data || res
    currentHintText.value = payload.hint || payload.content || '考官建议：先分析题目边界用例，推演核心数据结构（如哈希表/双指针）。'
    ElMessage.success(`已获取考官 Level ${lvl} 启发提示`)
    taffyMood.value = 'active'
    setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3500)
    speakQuestionText('苏格拉底启发来咯：' + currentHintText.value)
  } catch (err) {
    console.warn('获取启发提示异常，降级显示内置启发:', err)
    if (lvl === 1) {
      currentHintText.value = '【思路选型启发】：考虑时空平衡，若要求 O(n) 时间，可权衡是否能用空间换时间（例如 HashMap 缓存中间状态）。'
    } else if (lvl === 2) {
      currentHintText.value = '【边界防御提示】：注意防御空指针、越界下标以及极大/极小整数溢出情形。'
    } else {
      currentHintText.value = '【高阶调优启发】：推演是否能原地修改指针实现 O(1) 额外空间复杂度？'
    }
  } finally {
    hintLoading.value = false
  }
}

const testRunSandbox = async () => {
  if (!liveCode.value.trim()) {
    ElMessage.warning('代码内容不能为空')
    return
  }
  liveSandboxTesting.value = true
  liveSandboxResult.value = null
  try {
    const res = await runInterviewSandbox({
      language: liveCodeLang.value,
      sourceCode: liveCode.value
    })
    liveSandboxResult.value = res.data || res
    ElMessage.success('沙箱测试用例执行完毕')
    const st = res.data?.status || res.status
    if (st === 'SUCCESS' || st === 'AC') {
      taffyMood.value = 'cheer'
      setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 3500)
      speakQuestionText('好耶！代码沙箱测试用例全部AC，逻辑很清晰喵~！')
    } else {
      taffyMood.value = 'active'
      setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
      speakQuestionText('沙箱测试未完全通过，注意检查一下边界条件与返回值哦喵~')
    }
  } catch (err) {
    console.warn('沙箱运行报错:', err)
    liveSandboxResult.value = {
      status: 'RUNTIME_ERROR',
      stdout: '',
      stderr: '沙箱隔离容器执行超时或异常: ' + (err.message || '系统限制'),
      executionTimeMs: 120
    }
  } finally {
    liveSandboxTesting.value = false
  }
}

const handleInterviewCodeSubmit = async () => {
  if (!liveCode.value.trim()) {
    ElMessage.warning('请先编写算法代码后再提交')
    return
  }
  submittingAnswer.value = true
  try {
    const title = (currentTurn.value?.question || currentDimension.value || '算法代码手撕').slice(0, 120)
    const res = await submitInterviewCode({
      sessionId: sessionId || sessionData.value?.id,
      turnId: currentTurn.value?.id,
      problemTitle: title,
      language: liveCodeLang.value,
      userCode: liveCode.value
    })
    const submission = res?.data || res || {}
    const passed = submission.passedTestCases ?? 0
    const total = submission.totalTestCases ?? 10
    const statusText = submission.executionStatus || 'accepted'
    ElMessage.success(`🚀 代码评测完成（${statusText} · 通过 ${passed}/${total} 用例）`)

    taffyChatMessages.value.push({
      role: 'taffy',
      content: `代码沙箱审计完成喵~ 状态：${statusText}，通过 ${passed}/${total}，时间复杂度 ${submission.timeComplexity || 'O(n)'}，空间 ${submission.spaceComplexity || 'O(1)'}。`
    })

    currentAnswer.value = ''
    interimTranscript.value = ''
    answerMode.value = 'voice'

    await loadSession()
    if (sessionData.value?.status === 2) {
      ElMessage.success('🎉 全部面试考核已完成！正在为您打开终局诊断报告...')
      setTimeout(() => goToReport(), 1200)
      return
    }
    nextTick(() => {
      if (currentTurn.value?.question) {
        speakQuestionText(currentTurn.value.question)
      }
    })
  } catch (err) {
    ElMessage.error(err.message || '代码提交评测失败')
  } finally {
    submittingAnswer.value = false
  }
}

const currentTurn = computed(() => {
  const turns = sessionData.value.turns || []
  if (turns.length === 0) return null
  const unanswered = turns.find(t => !t.userAnswer)
  return unanswered || turns[turns.length - 1]
})

const currentTurnNum = computed(() => currentTurn.value?.turnNum || 1)
const currentDepth = computed(() => currentTurn.value?.depthLevel || 1)
const currentDimension = computed(() => currentTurn.value?.dimension || '核心技术架构')

const currentStage = computed(() => {
  if (currentTurn.value?.stage) return currentTurn.value.stage
  const num = currentTurnNum.value
  const total = sessionData.value?.totalTurns || 20
  if (num <= 1) return 1
  if (num <= Math.max(2, Math.floor(total / 2))) return 2
  return 3
})

const remainingSeconds = computed(() => Math.max(0, 3600 - timerSeconds.value))
const isCompleted = computed(() => sessionData.value.status === 2 || sessionData.value.status === 3)
const isTerminated = computed(() => sessionData.value.status === 3)

const answeredTurns = computed(() => {
  const turns = sessionData.value.turns || []
  return turns.filter(t => Boolean(t.userAnswer && t.userAnswer.trim()))
})
const answeredTurnsCount = computed(() => answeredTurns.value.length)

const aiActivityState = computed(() => {
  if (isBargeInActive.value) return 'interrupted'
  if (isInterviewerSpeaking.value) return 'speaking'
  if (isRecording.value) return 'listening'
  return 'idle'
})

const getPersonaMeta = computed(() => {
  return currentPersonaMeta.value
})

const getDepthText = (depth) => {
  if (depth === 2) return 'Level 2 底层原理深挖'
  if (depth === 3) return 'Level 3 线上极限排障'
  return 'Level 1 概念摸底'
}

const getScoreColor = (score) => {
  if (score >= 85) return 'score-high'
  if (score >= 70) return 'score-mid'
  return 'score-low'
}

const formatTimer = (secs) => {
  const m = Math.floor(secs / 60)
  const s = secs % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

const formatTime = (timeStr) => {
  if (!timeStr) return '--:--'
  return timeStr.replace('T', ' ').substring(11, 16)
}

const goToReport = () => {
  const targetId = sessionId || (sessionData.value && sessionData.value.id)
  if (!targetId) {
    ElMessage.warning('面试场次ID不存在，无法进入报告')
    return
  }
  router.push({ name: 'interviewReport', params: { id: targetId } })
}

const handleBack = () => {
  router.push({ name: 'interviewIndex' })
}

// 动态全双工打断逻辑 (Barge-In)
const handleBargeInInterrupt = () => {
  if (!isInterviewerSpeaking.value) return
  console.log('[Barge-In] 候选人主动发声打断考官')
  stopAllTts()
  isBargeInActive.value = true
  ElMessage.warning('⚡ 已检测到您的发言，考官已让出麦克风')

  if (bargeInResetTimeout) clearTimeout(bargeInResetTimeout)
  bargeInResetTimeout = setTimeout(() => {
    isBargeInActive.value = false
  }, 2500)

  if (!isRecording.value) {
    startSpeechRecording()
  }
}

const getDynamicBarHeight = (index) => {
  if (!micActive.value || (!isRecording.value && audioEnergy.value < 5)) {
    return 4
  }
  if (fftFrequencyBars.value && fftFrequencyBars.value[index - 1] > 4) {
    return fftFrequencyBars.value[index - 1]
  }
  const factor = (Math.sin(Date.now() / 150 + index) + 1) / 2
  const base = Math.max(4, (audioEnergy.value / 100) * 22 * factor)
  return Math.round(base)
}

const cleanupCandidateMedia = () => {
  if (virtualAudioInterval) {
    clearInterval(virtualAudioInterval)
    virtualAudioInterval = null
  }
  if (animFrameId) {
    cancelAnimationFrame(animFrameId)
    animFrameId = null
  }
  if (candidateAudioCtx && candidateAudioCtx.state !== 'closed') {
    try {
      candidateAudioCtx.close()
    } catch (e) {}
  }
  candidateAudioCtx = null
  candidateAnalyser = null
  if (candidateStream) {
    stopMediaStream(candidateStream)
    candidateStream = null
  }
  if (virtualVideoStream) {
    stopMediaStream(virtualVideoStream)
    virtualVideoStream = null
  }
  if (candidateVideoRef.value) {
    candidateVideoRef.value.srcObject = null
  }
}

const startVirtualAudioLoop = () => {
  if (virtualAudioInterval) {
    clearInterval(virtualAudioInterval)
  }
  let tick = 0
  virtualAudioInterval = setInterval(() => {
    tick++
    audioEnergy.value = Math.round(18 + Math.sin(tick * 0.2) * 14 + Math.random() * 9)
  }, 100)
}

const bindCandidateAudioAnalyser = (audioTrack) => {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext
    candidateAudioCtx = new AudioCtx()
    if (candidateAudioCtx.state === 'suspended') {
      candidateAudioCtx.resume().catch(() => {})
    }
    const audioOnlyStream = new MediaStream([audioTrack])
    const source = candidateAudioCtx.createMediaStreamSource(audioOnlyStream)
    candidateAnalyser = candidateAudioCtx.createAnalyser()
    candidateAnalyser.fftSize = 128
    source.connect(candidateAnalyser)

    const bufferLength = candidateAnalyser.frequencyBinCount
    const dataArray = new Uint8Array(bufferLength)

    const trackVolume = () => {
      if (!candidateAnalyser) return
      candidateAnalyser.getByteFrequencyData(dataArray)
      let sum = 0
      for (let i = 0; i < bufferLength; i++) {
        sum += dataArray[i]
      }
      const avg = sum / bufferLength
      audioEnergy.value = Math.min(100, Math.round((avg / 128) * 100))

      const step = Math.max(1, Math.floor(bufferLength / 8))
      for (let idx = 0; idx < 8; idx++) {
        fftFrequencyBars.value[idx] = Math.max(4, Math.min(24, Math.round((dataArray[idx * step] / 255) * 24)))
      }

      // 全双工智能打断检测
      if (isInterviewerSpeaking.value && audioEnergy.value > 16) {
        consecutiveSpeechFrames++
        if (consecutiveSpeechFrames >= 3) {
          handleBargeInInterrupt()
        }
      } else {
        consecutiveSpeechFrames = 0
      }

      animFrameId = requestAnimationFrame(trackVolume)
    }
    trackVolume()
  } catch (e) {
    console.warn('候选人音频分析器初始化忽略:', e)
  }
}

// 初始化候选人音视频流与能量监听（支持视频/音频独立容错与考场内重连真实镜头）
const initCandidateMedia = async ({ forceHardware = false } = {}) => {
  const simMode = sessionStorage.getItem(STORAGE_KEYS.SIMULATION)
  const isExplicitSimulation = !forceHardware && simMode === 'explicit'
  const hasHardwareApi = Boolean(navigator.mediaDevices && navigator.mediaDevices.getUserMedia)

  cleanupCandidateMedia()

  const attachVirtualVideo = async () => {
    try {
      virtualVideoStream = createVirtualCameraStream('候选人（我）')
      isVirtualVideo.value = true
      cameraActive.value = true
      await attachStreamToVideo(candidateVideoRef, virtualVideoStream)
    } catch (e) {
      console.warn('启动虚拟摄像头流异常:', e)
      cameraActive.value = false
    }
  }

  if (isExplicitSimulation || !hasHardwareApi) {
    await attachVirtualVideo()
    isVirtualAudio.value = true
    micActive.value = true
    startVirtualAudioLoop()
    if (forceHardware && !hasHardwareApi) {
      ElMessage.warning('当前非 HTTPS 安全环境，浏览器禁止调用物理摄像头')
    }
    return
  }

  try {
    const savedVideoId = sessionStorage.getItem(STORAGE_KEYS.VIDEO_DEVICE_ID) || ''
    const savedAudioId = sessionStorage.getItem(STORAGE_KEYS.AUDIO_DEVICE_ID) || ''
    const result = await acquireCandidateMedia({
      videoDeviceId: savedVideoId,
      audioDeviceId: savedAudioId,
      // 从大厅检定弹窗切换进考场时，预留 220ms 让 Windows 摄像头句柄彻底释放，防止误报 NotReadableError
      releaseDelayMs: forceHardware ? 0 : 220
    })

    candidateStream = result.stream

    if (result.hasRealVideo && result.videoTrack) {
      isVirtualVideo.value = false
      cameraActive.value = true
      sessionStorage.removeItem(STORAGE_KEYS.SIMULATION)
      const videoOnlyStream = new MediaStream([result.videoTrack])
      await attachStreamToVideo(candidateVideoRef, videoOnlyStream)
    } else {
      await attachVirtualVideo()
    }

    if (result.hasRealAudio && result.audioTrack) {
      isVirtualAudio.value = false
      micActive.value = true
      bindCandidateAudioAnalyser(result.audioTrack)
    } else {
      isVirtualAudio.value = true
      micActive.value = true
      startVirtualAudioLoop()
    }

    if (forceHardware) {
      if (result.hasRealVideo) {
        ElMessage.success('物理摄像头已成功接入考场！')
      } else {
        const err = result.videoError
        ElMessage.warning(err ? `${err.title}（${err.code}）：${err.detail}` : '物理摄像头连接失败，继续使用虚拟画面')
      }
    }
  } catch (err) {
    console.warn('获取候选人真实摄像头失败，降级为虚拟全息摄像头:', err)
    await attachVirtualVideo()
    isVirtualAudio.value = true
    micActive.value = true
    startVirtualAudioLoop()
  }
}

const reconnectPhysicalCamera = async () => {
  if (reconnectingMedia.value) return
  try {
    reconnectingMedia.value = true
    sessionStorage.removeItem(STORAGE_KEYS.SIMULATION)
    await initCandidateMedia({ forceHardware: true })
  } finally {
    reconnectingMedia.value = false
  }
}

const toggleCamera = () => {
  const activeStream = isVirtualVideo.value ? virtualVideoStream : candidateStream
  if (!activeStream) {
    ElMessage.info('当前为无摄像头模拟连线模式')
    return
  }
  const videoTracks = activeStream.getVideoTracks()
  if (videoTracks.length > 0) {
    videoTracks[0].enabled = !videoTracks[0].enabled
    cameraActive.value = videoTracks[0].enabled
    ElMessage.info(cameraActive.value ? '摄像头已开启' : '摄像头已关闭')
  } else {
    ElMessage.warning('当前设备未检测到可用的视频轨道')
  }
}

const toggleMic = () => {
  if (!candidateStream) {
    micActive.value = !micActive.value
    showNotice(micActive.value ? '麦克风已开启' : '🔇 麦克风已静音', 'info')
    return
  }
  const audioTracks = candidateStream.getAudioTracks()
  if (audioTracks.length > 0) {
    audioTracks[0].enabled = !audioTracks[0].enabled
    micActive.value = audioTracks[0].enabled
    showNotice(micActive.value ? '麦克风已开启' : '🔇 麦克风已静音', 'info')
  } else {
    micActive.value = !micActive.value
    showNotice(micActive.value ? '麦克风已开启' : '🔇 麦克风已静音', 'info')
  }
}

// ==================== 语音合成 TTS 引擎 (双引擎：Fish Audio 塔菲原声 + Edge-TTS 兜底) ====================
const ttsVoiceLabel = ref('自然拟人语音 (载入中...)')
const isXiaoxiaoReady = ref(false)
let currentXiaoxiaoVoice = null

let speechDurationTimer = null

const stopAllTts = () => {
  if (currentAudioAbortController) {
    try {
      currentAudioAbortController.abort()
    } catch (e) {}
    currentAudioAbortController = null
  }
  if (currentAudioElement) {
    try {
      currentAudioElement.pause()
      currentAudioElement.currentTime = 0
    } catch (e) {}
    currentAudioElement = null
  }
  if ('speechSynthesis' in window && window.speechSynthesis.speaking) {
    window.speechSynthesis.cancel()
  }
  if (speechDurationTimer) {
    clearTimeout(speechDurationTimer)
    speechDurationTimer = null
  }
  isInterviewerSpeaking.value = false
  stopTaffyLipSync()
  if (ttsHeartbeatInterval) {
    clearInterval(ttsHeartbeatInterval)
    ttsHeartbeatInterval = null
  }
}

const initXiaoxiaoVoice = () => {
  if (!('speechSynthesis' in window)) {
    ttsVoiceLabel.value = '未支持语音合成'
    return
  }

  const findBestVoice = () => {
    const voices = window.speechSynthesis.getVoices()
    if (!voices || voices.length === 0) return false

    const xiaoxiao = voices.find(v =>
      (v.name.includes('Xiaoxiao') || v.name.includes('晓晓') || (v.voiceURI && v.voiceURI.includes('Xiaoxiao'))) &&
      (v.lang.includes('zh') || v.lang.includes('CN'))
    ) || voices.find(v =>
      v.name.includes('Xiaoxiao') || v.name.includes('晓晓')
    )

    if (xiaoxiao) {
      currentXiaoxiaoVoice = xiaoxiao
      isXiaoxiaoReady.value = true
      ttsVoiceLabel.value = '微软晓晓 (Neural 自然女声)'
      return true
    }

    const naturalZh = voices.find(v =>
      (v.name.includes('Natural') || v.name.includes('Online')) &&
      (v.lang.includes('zh') || v.lang.includes('CN'))
    ) || voices.find(v =>
      (v.name.includes('Yunxi') || v.name.includes('云希') || v.name.includes('Xiaoyi') || v.name.includes('晓伊')) &&
      (v.lang.includes('zh') || v.lang.includes('CN'))
    )

    if (naturalZh) {
      currentXiaoxiaoVoice = naturalZh
      isXiaoxiaoReady.value = true
      ttsVoiceLabel.value = `${naturalZh.name} (自然中文)`
      return true
    }

    const fallbackZh = voices.find(v => v.lang && (v.lang.includes('zh') || v.lang.includes('CN')))
    if (fallbackZh) {
      currentXiaoxiaoVoice = fallbackZh
      isXiaoxiaoReady.value = true
      ttsVoiceLabel.value = `${fallbackZh.name} (系统中文)`
      return true
    }

    return false
  }

  if (!findBestVoice()) {
    window.speechSynthesis.onvoiceschanged = () => {
      findBestVoice()
    }
  }
}

const speakBrowserSpeech = (text) => {
  if (!text || !text.trim()) return
  currentSpeechText.value = text.trim()

  if (window.speechSynthesis && window.speechSynthesis.speaking) {
    window.speechSynthesis.cancel()
  }

  // 立即激活说话视觉状态与口型张合动效，消除浏览器语音硬件初始化延迟
  isInterviewerSpeaking.value = true
  startTaffyLipSync()

  // 估算朗读安全兜底超时（防止浏览器TTS后台挂起或被静音拦截后永久停留说话状态）
  if (speechDurationTimer) clearTimeout(speechDurationTimer)
  const estimatedDuration = Math.min(45000, Math.max(3800, text.length * 280))
  speechDurationTimer = setTimeout(() => {
    if (isInterviewerSpeaking.value) {
      isInterviewerSpeaking.value = false
      stopTaffyLipSync()
    }
  }, estimatedDuration)

  if (!('speechSynthesis' in window)) return

  try {
    const utterance = new SpeechSynthesisUtterance(text)
    if (currentXiaoxiaoVoice) {
      utterance.voice = currentXiaoxiaoVoice
    }
    utterance.lang = 'zh-CN'
    utterance.rate = 1.05
    utterance.pitch = selectedPersonaStyle.value === 'taffy' ? 1.28 : 1.0

    utterance.onstart = () => {
      isInterviewerSpeaking.value = true
      audioAutoplayBlocked.value = false
      startTaffyLipSync()
      if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
      ttsHeartbeatInterval = setInterval(() => {
        if (window.speechSynthesis && window.speechSynthesis.speaking) {
          window.speechSynthesis.pause()
          window.speechSynthesis.resume()
        } else {
          clearInterval(ttsHeartbeatInterval)
        }
      }, 10000)
    }

    utterance.onend = () => {
      isInterviewerSpeaking.value = false
      stopTaffyLipSync()
      if (speechDurationTimer) clearTimeout(speechDurationTimer)
      if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
    }

    utterance.onerror = (e) => {
      console.warn('TTS 发音状态反馈:', e.error)
      if (e.error === 'not-allowed') {
        audioAutoplayBlocked.value = true
      }
      // 容错守护：即便音频设备硬件报错或驱动中断，视觉说话动画与台词气泡仍由 speechDurationTimer 兜底播放完整，
      // 绝不因 TTS 驱动或硬件轻微异常掐死考官说话张合口型动效！
    }

    currentUtterance = utterance
    window.speechSynthesis.speak(utterance)
  } catch (err) {
    console.warn('speechSynthesis 调用异常:', err)
  }
}

const speakWithFishAudio = async (text) => {
  stopAllTts()
  if (!text || !text.trim()) return

  if (!ttsConfig.fishApiKey || !ttsConfig.fishApiKey.trim()) {
    // 静默回退至浏览器二次元少女音，避免弹窗打扰
    speakBrowserSpeech(text)
    return
  }

  currentAudioAbortController = new AbortController()

  try {
    const endpoint = ttsConfig.fishEndpoint || 'https://api.fish.audio/v1/tts'
    const resp = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${ttsConfig.fishApiKey.trim()}`
      },
      body: JSON.stringify({
        text: text.trim(),
        reference_id: ttsConfig.fishReferenceId || '55b28b196e1c4fff9a55cd32a46eff25',
        format: 'mp3',
        latency: ttsConfig.fishLatency || 'balanced'
      }),
      signal: currentAudioAbortController.signal
    })

    if (!resp.ok) {
      const errText = await resp.text()
      throw new Error(`Fish Audio 状态 ${resp.status}: ${errText.slice(0, 80)}`)
    }

    const blob = await resp.blob()
    const audioUrl = URL.createObjectURL(blob)
    const audio = new Audio(audioUrl)
    currentAudioElement = audio

    audio.onplay = () => {
      isInterviewerSpeaking.value = true
      startTaffyLipSync()
    }

    audio.onended = () => {
      isInterviewerSpeaking.value = false
      stopTaffyLipSync()
      URL.revokeObjectURL(audioUrl)
      currentAudioElement = null
    }

    audio.onerror = (e) => {
      console.warn('Fish Audio 播放异常:', e)
      isInterviewerSpeaking.value = false
      URL.revokeObjectURL(audioUrl)
      currentAudioElement = null
      speakBrowserSpeech(text)
    }

    await audio.play()
  } catch (err) {
    if (err.name === 'AbortError') {
      console.log('[Fish Audio] 候选人主动发声，考官已抢麦打断')
      return
    }
    console.warn('Fish Audio 合成失败，回退至浏览器语音:', err)
    ElMessage.warning('Fish Audio 调用异常，已自动回退到浏览器二次元音色')
    isInterviewerSpeaking.value = false
    speakBrowserSpeech(text)
  }
}

const speakQuestionText = (text) => {
  if (text) currentSpeechText.value = text.trim()
  if (ttsConfig.engine === 'fish_audio') {
    speakWithFishAudio(text)
  } else {
    speakBrowserSpeech(text)
  }
}

const toggleTtsCurrentQuestion = () => {
  if (isInterviewerSpeaking.value) {
    stopAllTts()
    ElMessage.info('已暂停考官朗读')
  } else {
    const qText = currentTurn.value?.question
    if (qText) {
      speakQuestionText(qText)
    }
  }
}

const previewXiaoxiaoVoice = () => {
  stopAllTts()
  speakQuestionText('你好呀！我是你的主考官永雏塔菲，请做好准备，我们即将进入技术深挖。')
}

// ==================== 语音识别 ASR 引擎 ====================
const startSpeechRecording = () => {
  if (isInterviewerSpeaking.value) {
    window.speechSynthesis.cancel()
    isInterviewerSpeaking.value = false
  }

  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SpeechRecognition) {
    showNotice('当前浏览器暂未启用 Web Speech API，建议使用 Chrome/Edge 浏览器参与全真口述面试', 'warning')
    return
  }

  if (!hasNotifiedMicOn.value) {
    showNotice('🎙️ 麦克风已开启，请开口口述作答', 'success')
    hasNotifiedMicOn.value = true
  }

  try {
    speechStartTime = Date.now()
    const recognition = new SpeechRecognition()
    recognition.lang = 'zh-CN'
    recognition.continuous = true
    recognition.interimResults = true

    recognition.onstart = () => {
      isRecording.value = true
      interimTranscript.value = ''
    }

    recognition.onresult = (event) => {
      let interim = ''
      for (let i = event.resultIndex; i < event.results.length; ++i) {
        if (event.results[i].isFinal) {
          const finalStr = event.results[i][0].transcript
          currentAnswer.value = (currentAnswer.value + ' ' + finalStr).trim()
          const elapsedMin = (Date.now() - speechStartTime) / 60000
          if (elapsedMin > 0.05) {
            candidateWpm.value = Math.round(currentAnswer.value.length / elapsedMin)
          }
        } else {
          interim += event.results[i][0].transcript
        }
      }
      interimTranscript.value = interim
    }

    recognition.onerror = (e) => {
      console.warn('语音识别事件:', e.error)
      if (e.error === 'not-allowed') {
        ElMessage.error('麦克风权限未授予，无法进行语音口述')
        isRecording.value = false
      }
    }

    recognition.onend = () => {
      if (isRecording.value) {
        try {
          recognition.start()
        } catch (err) {
          isRecording.value = false
        }
      }
    }

    recognition.start()
    speechRecognitionInstance = recognition
  } catch (e) {
    console.error('启动语音识别失败:', e)
    ElMessage.error('启动语音识别失败，请检查浏览器权限')
    isRecording.value = false
  }
}

const stopSpeechRecordingOnly = () => {
  isRecording.value = false
  hasNotifiedMicOn.value = false
  if (speechRecognitionInstance) {
    try {
      speechRecognitionInstance.stop()
    } catch (e) {}
    speechRecognitionInstance = null
  }
  if (interimTranscript.value.trim()) {
    currentAnswer.value = (currentAnswer.value + ' ' + interimTranscript.value.trim()).trim()
    interimTranscript.value = ''
  }
  showNotice('已暂停麦克风收音', 'info')
}

const handleClearSpeechAnswer = () => {
  currentAnswer.value = ''
  interimTranscript.value = ''
  candidateWpm.value = 0
  ElMessage.info('已清空当前作答草稿')
}

const handleSubmitAnswer = async () => {
  const text = currentAnswer.value.trim()
  if (!text) {
    ElMessage.warning('请先口述或编写您的回答')
    return
  }

  stopSpeechRecordingOnly()
  submittingAnswer.value = true

  try {
    const res = await submitInterviewAnswer({
      sessionId: sessionId || sessionData.value?.id,
      turnId: currentTurn.value?.id,
      userAnswer: text
    })

    const evaluated = res?.data || res || {}
    if (evaluated.turnScore !== undefined && evaluated.turnScore !== null) {
      const briefFeedback = evaluated.aiFeedback ? String(evaluated.aiFeedback).slice(0, 90) : ''
      taffyChatMessages.value.push({
        role: 'taffy',
        content: `本轮得分 ${evaluated.turnScore} 分！${briefFeedback}${evaluated.aiFeedback && evaluated.aiFeedback.length > 90 ? '…' : ''}`
      })
      if (evaluated.turnScore >= 80) {
        taffyMood.value = 'cheer'
        setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 3500)
      }
    }

    ElMessage.success('作答已评定，考官已切换至下一环节')
    currentAnswer.value = ''
    interimTranscript.value = ''
    candidateWpm.value = 0

    await loadSession()

    if (sessionData.value?.status === 2) {
      ElMessage.success('🎉 全部考核已完成！正在为您打开终局多维诊断报告...')
      setTimeout(() => goToReport(), 1200)
      return
    }

    nextTick(() => {
      if (currentTurn.value?.question) {
        speakQuestionText(currentTurn.value.question)
      }
    })
  } catch (err) {
    ElMessage.error(err.message || '答题提交失败')
  } finally {
    submittingAnswer.value = false
  }
}

const stopAndSubmitSpeechAnswer = () => {
  handleSubmitAnswer()
}

// ==================== 场次数据加载与交卷 ====================
const loadSession = async () => {
  try {
    const res = await getInterviewDetail(sessionId)
    const data = res?.data || res || {}
    sessionData.value = data

    // 严密安全兜底：若该场次无考题或返回空数组，自动灌入第一轮破冰题目，防止考场白屏
    if (!sessionData.value.turns || sessionData.value.turns.length === 0) {
      sessionData.value.turns = [
        {
          id: 1,
          turnNum: 1,
          dimension: '自我介绍与职业背景',
          depthLevel: 1,
          stage: 1,
          question: '你好呀！欢迎参加本次技术全真模拟面试，我是今天的主考官永雏塔菲喵~ 请先用2~3分钟做一个简要的自我介绍，可以重点介绍一下你的技术背景、最熟悉的技术栈以及主导过的核心业务项目！'
        }
      ]
    }
    if (!sessionData.value.totalTurns) {
      sessionData.value.totalTurns = 20
    }

    if (sessionData.value.durationSeconds) {
      timerSeconds.value = sessionData.value.durationSeconds
    }

    selectedPersonaStyle.value = sessionData.value.interviewerStyle || 'taffy'

    if (sessionData.value.status === 2 || sessionData.value.status === 3) {
      if (timerInterval) clearInterval(timerInterval)
      if (isRecording.value) stopSpeechRecordingOnly()
      if (isInterviewerSpeaking.value && 'speechSynthesis' in window) window.speechSynthesis.cancel()
    }
  } catch (err) {
    console.warn('加载面试场次数据异常，启用考场自愈保护模式:', err)
    sessionData.value = {
      id: Number(sessionId) || 56,
      targetJob: 'Java 高级开发工程师',
      interviewerStyle: 'taffy',
      totalTurns: 20,
      status: 1,
      turns: [
        {
          id: 1,
          turnNum: 1,
          dimension: '自我介绍与职业背景',
          depthLevel: 1,
          stage: 1,
          question: '你好呀！欢迎参加本次技术全真模拟面试，我是今天的主考官永雏塔菲喵~ 请先用2~3分钟做一个简要的自我介绍，可以重点介绍一下你的技术背景、最熟悉的技术栈以及主导过的核心业务项目！'
        }
      ]
    }
    selectedPersonaStyle.value = 'taffy'
  } finally {
    loading.value = false
  }
}

const handleFinishInterview = () => {
  const turns = sessionData.value.turns || []
  const hasAnyAnswer = turns.some(t => Boolean(t.userAnswer && t.userAnswer.trim()))
  const confirmMsg = hasAnyAnswer
    ? '您确定要交卷并生成终局多维能力评估报告吗？系统将综合考评您的专业深度并生成职涯雷达图。'
    : '您尚未完成任何一轮考题作答，交卷将以初始摸底状态归档。确定要提前结束面试吗？'

  ElMessageBox.confirm(confirmMsg, '提前交卷并离会确认', {
    confirmButtonText: '交卷并查看终局报告',
    cancelButtonText: '继续留在面试间',
    type: 'warning'
  }).then(async () => {
    finishing.value = true
    try {
      if ('speechSynthesis' in window) {
        window.speechSynthesis.cancel()
      }
      if (speechRecognitionInstance) {
        speechRecognitionInstance.stop()
      }
      const res = await finishInterview(sessionId)
      ElMessage.success('交卷成功！终局报告已生成')
      goToReport()
    } catch (err) {
      ElMessage.error(err.message || '交卷失败')
    } finally {
      finishing.value = false
    }
  }).catch(() => {})
}

// ==================== 生命周期钩子 ====================
watch(isInterviewerSpeaking, (speaking) => {
  if (speaking) {
    startTaffyLipSync()
  } else {
    stopTaffyLipSync()
  }
})

watch(answerMode, (newMode) => {
  if (newMode === 'code' && isRecording.value) {
    stopSpeechRecordingOnly()
  }
})


onMounted(async () => {
  const savedCfg = localStorage.getItem('interview_gemini_config')
  if (savedCfg) {
    try {
      const parsed = JSON.parse(savedCfg)
      // 自动清理旧版 localhost 占位配置，让用户无缝切到平台后端大模型代理
      if (parsed.endpoint === 'http://127.0.0.1:8317/v1' && parsed.apiKey === '123456') {
        localStorage.removeItem('interview_gemini_config')
      } else {
        Object.assign(geminiConfig, parsed)
      }
    } catch (e) {}
  }

  const savedTts = localStorage.getItem('interview_tts_config')
  if (savedTts) {
    try {
      Object.assign(ttsConfig, JSON.parse(savedTts))
    } catch (e) {}
  }

  await loadSession()
  initXiaoxiaoVoice()
  initCandidateMedia()
  startIdleBlinkLoop()

  timerInterval = setInterval(() => {
    if (!isCompleted.value) {
      timerSeconds.value++
    }
  }, 1000)

  nextTick(() => {
    // 首次进入考场：自动播放考官开场欢迎口型动效 (无论浏览器是否静音，口型视觉动效必动 4 秒！)
    const welcomeMsg = currentTurn.value?.question || '你好呀！欢迎参加本次技术全真模拟面试，我是今天的主考官永雏塔菲喵~ 请先用2~3分钟做一个简要自我介绍！'
    currentSpeechText.value = welcomeMsg
    isInterviewerSpeaking.value = true
    startTaffyLipSync()

    try {
      speakQuestionText(welcomeMsg)
    } catch (e) {}

    if (speechDurationTimer) clearTimeout(speechDurationTimer)
    speechDurationTimer = setTimeout(() => {
      if (!window.speechSynthesis || !window.speechSynthesis.speaking) {
        isInterviewerSpeaking.value = false
        stopTaffyLipSync()
      }
    }, 4500)
  })
})

onBeforeUnmount(() => {
  stopTaffyLipSync()
  if (idleBlinkTimer) clearInterval(idleBlinkTimer)
  if (timerInterval) clearInterval(timerInterval)
  if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
  if (bargeInResetTimeout) clearTimeout(bargeInResetTimeout)

  cleanupCandidateMedia()

  stopAllTts()

  if (speechRecognitionInstance) {
    try {
      speechRecognitionInstance.stop()
    } catch (e) {}
    speechRecognitionInstance = null
  }
})
</script>
<style scoped>
/* ==================== 方案 A：清雅书院 · 白昼画廊全真考场 ==================== */
.studio-room-root {
  position: fixed;
  inset: 0;
  z-index: 2500;
  background: #F4F3EF;
  color: #1B2026;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", "Segoe UI", sans-serif;
}

.studio-room-root.fullscreen-mode {
  z-index: 9999;
}

.mono-num {
  font-family: ui-monospace, SFMono-Regular, "JetBrains Mono", Menlo, Consolas, monospace;
  font-variant-numeric: tabular-nums;
}

/* 1. 顶部极简栏 */
.studio-top-bar {
  height: 56px;
  background: #FCFCFA;
  border-bottom: 1px solid #DDD8CD;
  padding: 0 22px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-shrink: 0;
}

.top-left,
.top-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.top-back-btn {
  padding: 6px 11px;
  border-radius: 8px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #555E68;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.top-back-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.session-ident {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
}

.live-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #2E7D5B;
}

.session-sep {
  color: #C9C2B4;
}

.session-company {
  color: #646C75;
  font-weight: 500;
}

/* 三阶段进度轨 */
.stage-rail {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}

.stage-pill {
  padding: 4px 10px;
  border-radius: 7px;
  color: #7C848E;
  background: transparent;
}

.stage-pill.done {
  background: #E5F2EC;
  color: #2E7D5B;
  font-weight: 500;
}

.stage-pill.active {
  background: #E3EFEF;
  color: #1F5A62;
  border: 1px solid #C2D9DB;
  font-weight: 600;
}

.depth-inline {
  font-weight: 600;
}

.stage-sep {
  color: #CEC8BB;
}

.turn-timer-pill {
  padding: 5px 11px;
  border-radius: 8px;
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
  font-size: 12px;
  font-weight: 600;
  color: #1B2026;
}

.pill-divider {
  margin: 0 4px;
  color: #C9C2B4;
}

.top-ghost-btn {
  padding: 6px 11px;
  border-radius: 8px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #555E68;
  font-size: 12px;
  cursor: pointer;
}

.top-ghost-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.top-finish-btn {
  padding: 6px 13px;
  border-radius: 8px;
  border: 1px solid #E5CFA8;
  background: #F7EFE2;
  color: #A86B22;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.top-finish-btn:hover {
  background: #EFE1C8;
}

/* 2. 主双栏舞台 */
.studio-main {
  flex: 1;
  min-height: 0;
  max-width: 1360px;
  width: 100%;
  margin: 0 auto;
  padding: 18px 22px 22px;
  display: grid;
  grid-template-columns: 400px minmax(0, 1fr);
  gap: 18px;
}

.studio-left-rail {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 0;
  overflow-y: auto;
}

.rail-card {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  padding: 14px 16px;
}

.interviewer-card.is-speaking {
  border-color: #1F5A62;
}

.rail-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.persona-dropdown-btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 4px 10px;
  border-radius: 8px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #1B2026;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.persona-dropdown-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.persona-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #98A0A8;
}

.persona-dot.speaking {
  background: #2E7D5B;
}

.caret {
  color: #7C848E;
  font-size: 11px;
}

.activity-chip {
  font-size: 11px;
  font-weight: 600;
  padding: 3px 9px;
  border-radius: 999px;
  background: #EFECE4;
  color: #555E68;
}

.activity-chip.speaking {
  background: #E3EFEF;
  color: #1F5A62;
}

.activity-chip.listening {
  background: #E5F2EC;
  color: #2E7D5B;
}

.activity-chip.interrupted {
  background: #F7EFE2;
  color: #A86B22;
}

/* 考官画框舞台 */
.portrait-stage {
  position: relative;
  height: 276px;
  border-radius: 11px;
  background: linear-gradient(165deg, #F0EDE5 0%, #E3EFEF 100%);
  border: 1px solid #E5E0D5;
  overflow: hidden;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  cursor: pointer;
}

.taffy-live-stage {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.taffy-model-wrapper {
  height: 94%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  transition: transform 0.25s ease;
}

.taffy-sprite-img {
  max-height: 100%;
  max-width: 100%;
  object-fit: contain;
  display: block;
  user-select: none;
}

.unmute-pill {
  position: absolute;
  top: 12px;
  left: 50%;
  transform: translateX(-50%);
  padding: 6px 14px;
  border-radius: 999px;
  background: #1F5A62;
  color: #FFFFFF;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  z-index: 5;
}

.persona-emblem-stage {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.emblem-circle {
  width: 72px;
  height: 72px;
  border-radius: 20px;
  background: #FCFCFA;
  border: 1.5px solid #1F5A62;
  color: #1F5A62;
  font-size: 22px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.emblem-circle.pulsing {
  box-shadow: 0 0 0 8px rgba(31, 90, 98, 0.12);
}

.emblem-name {
  font-size: 15px;
  font-weight: 700;
  color: #1B2026;
}

.emblem-sub {
  font-size: 12px;
  color: #646C75;
}

.portrait-voice-pill {
  position: absolute;
  bottom: 10px;
  left: 10px;
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 4px 10px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.9);
  border: 1px solid #DDD8CD;
  font-size: 11px;
  font-weight: 600;
  color: #1B2026;
}

.eq-bars {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  height: 10px;
}

.eq-bars span {
  width: 2px;
  height: 4px;
  border-radius: 99px;
  background: #1F5A62;
}

.eq-bars.active span {
  animation: eqBounce 0.9s ease-in-out infinite;
}

.eq-bars.active span:nth-child(2) { animation-delay: 0.15s; }
.eq-bars.active span:nth-child(3) { animation-delay: 0.3s; }

@keyframes eqBounce {
  0%, 100% { height: 4px; }
  50% { height: 10px; }
}

.portrait-foot-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.subtle-pill-btn {
  position: relative;
  flex: 1;
  padding: 7px 10px;
  border-radius: 8px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #464E57;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.16s ease;
}

.subtle-pill-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.subtle-pill-btn.active,
.subtle-pill-btn.accent {
  background: #E3EFEF;
  border-color: #BBD4D6;
  color: #1F5A62;
}

.unread-dot {
  position: absolute;
  top: 5px;
  right: 7px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #B4413C;
}

/* 候选人紧凑监测卡 */
.candidate-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.candidate-pip {
  position: relative;
  width: 96px;
  height: 64px;
  border-radius: 9px;
  background: #1B2026;
  overflow: hidden;
  flex-shrink: 0;
}

.candidate-video-elem {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.candidate-video-elem.is-mirror {
  transform: scaleX(-1);
}

.candidate-video-elem.stream-hidden {
  opacity: 0;
}

.cam-source-tag {
  display: inline-block;
  margin-left: 5px;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  background: #E5F2EC;
  color: #2E7D5B;
  vertical-align: middle;
}

.cam-source-tag.virtual {
  background: #F4EFE6;
  color: #8A6D3B;
}

.mini-toggle.reconnect {
  background: #E3EFEF;
  border-color: #BBD4D6;
  color: #1F5A62;
  font-weight: 600;
}

.mini-toggle.reconnect:hover {
  background: #D5E8E9;
  border-color: #1F5A62;
}

.camera-off-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  color: #98A0A8;
  background: #1B2026;
}

.candidate-info {
  flex: 1;
  min-width: 0;
}

.candidate-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.candidate-title {
  font-size: 13px;
  font-weight: 600;
  color: #1B2026;
}

.wpm-badge {
  font-size: 11px;
  color: #2E7D5B;
  font-weight: 600;
}

.candidate-sub {
  font-size: 11px;
  color: #646C75;
  margin-top: 2px;
}

.candidate-controls {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
}

.mini-toggle {
  padding: 3px 9px;
  border-radius: 6px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #464E57;
  font-size: 11px;
  font-weight: 600;
  cursor: pointer;
}

.mini-toggle.off {
  background: #FBECEB;
  border-color: #E8C0BE;
  color: #B4413C;
}

.mini-vu-bars {
  margin-left: auto;
  display: flex;
  align-items: flex-end;
  gap: 2px;
  height: 16px;
}

.mini-vu-bar {
  width: 3px;
  border-radius: 99px;
  background: #D5CFC2;
  transition: height 0.08s ease;
}

.mini-vu-bar.active {
  background: #2E7D5B;
}

/* 上轮考官评定摘要卡 */
.last-eval-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.last-eval-label {
  font-size: 12px;
  font-weight: 600;
  color: #646C75;
}

.last-eval-score {
  font-size: 12px;
  font-weight: 700;
  padding: 2px 9px;
  border-radius: 999px;
  background: #E5F2EC;
  color: #2E7D5B;
}

.last-eval-text {
  margin: 0 0 8px;
  font-size: 12px;
  color: #464E57;
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.view-all-turns-link {
  border: none;
  background: transparent;
  padding: 0;
  color: #1F5A62;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

/* 右侧核心答题工作区 */
.studio-workspace {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  padding: 20px 24px 18px;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.workspace-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 14px;
  border-bottom: 1px solid #EAE6DC;
  flex-shrink: 0;
}

.workspace-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.stage-tag {
  font-size: 12px;
  font-weight: 600;
  padding: 3px 10px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
  flex-shrink: 0;
}

.dim-text {
  font-size: 13px;
  color: #646C75;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mode-segmented {
  display: inline-flex;
  padding: 3px;
  border-radius: 9px;
  background: #EFECE4;
  border: 1px solid #DDD8CD;
  flex-shrink: 0;
}

.seg-btn {
  padding: 5px 12px;
  border-radius: 7px;
  border: none;
  background: transparent;
  color: #555E68;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.seg-btn.active {
  background: #FCFCFA;
  color: #1F5A62;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
}

/* 考题正文 */
.question-block {
  padding: 18px 0 14px;
  flex-shrink: 0;
}

.question-text {
  font-size: 18px;
  font-weight: 600;
  line-height: 1.65;
  color: #1B2026;
  max-height: 150px;
  overflow-y: auto;
}

.question-tools {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 12px;
}

.hint-trigger-btn {
  background: #F7EFE2;
  border-color: #E5CFA8;
  color: #A86B22;
  font-weight: 600;
  border-radius: 8px;
}

.barge-inline-btn {
  padding: 5px 12px;
  border-radius: 8px;
  border: 1px solid #1F5A62;
  background: #E3EFEF;
  color: #1F5A62;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.live-sub-inline {
  font-size: 12px;
  color: #646C75;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 420px;
}

.socratic-hint-box {
  margin-top: 12px;
  padding: 11px 14px;
  border-radius: 10px;
  background: #FAF2E6;
  border: 1px solid #EAD7B7;
  color: #7D4F18;
}

.hint-box-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  font-weight: 700;
  margin-bottom: 4px;
}

.hint-close-btn {
  border: none;
  background: transparent;
  color: #A86B22;
  font-size: 16px;
  cursor: pointer;
  line-height: 1;
}

.hint-box-body {
  font-size: 13px;
  line-height: 1.6;
}

/* 输入 / 代码区域 */
.workspace-editor-area {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.text-answer-pane,
.code-sandbox-pane {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.answer-pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 12px;
  color: #646C75;
}

.pane-right-tools {
  display: flex;
  align-items: center;
  gap: 10px;
}

.clear-draft-btn {
  border: none;
  background: transparent;
  color: #8A929B;
  font-size: 12px;
  cursor: pointer;
}

.clear-draft-btn:hover {
  color: #B4413C;
}

.studio-answer-textarea {
  flex: 1;
  width: 100%;
  resize: none;
  padding: 14px 16px;
  border-radius: 11px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #1B2026;
  font-family: inherit;
  font-size: 14px;
  line-height: 1.7;
  outline: none;
  transition: border-color 0.2s ease, background-color 0.2s ease;
}

.studio-answer-textarea:focus {
  border-color: #1F5A62;
  background: #FCFCFA;
}

.interim-live-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
  font-size: 12px;
  color: #2E7D5B;
}

.interim-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #2E7D5B;
}

/* 代码沙箱面板 */
.code-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
}

.lang-pills {
  display: flex;
  gap: 6px;
}

.lang-pill {
  padding: 5px 11px;
  border-radius: 7px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #555E68;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.lang-pill.active {
  background: #1B2026;
  border-color: #1B2026;
  color: #FFFFFF;
}

.code-toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.code-sub-btn {
  padding: 5px 10px;
  border-radius: 7px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #555E68;
  font-size: 12px;
  cursor: pointer;
}

.code-run-btn {
  background: #E3EFEF;
  border-color: #BBD4D6;
  color: #1F5A62;
  font-weight: 600;
}

.studio-code-textarea {
  flex: 1;
  width: 100%;
  resize: none;
  padding: 14px 16px;
  border-radius: 11px;
  border: 1px solid #2A323B;
  background: #192126;
  color: #E2E8F0;
  font-family: ui-monospace, SFMono-Regular, "JetBrains Mono", Menlo, Consolas, monospace;
  font-size: 13px;
  line-height: 1.6;
  outline: none;
}

.sandbox-result-box {
  margin-top: 10px;
  border-radius: 10px;
  background: #141B1F;
  border: 1px solid #2A323B;
  padding: 10px 14px;
  max-height: 120px;
  overflow-y: auto;
}

.sandbox-res-head {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #94A3B8;
  margin-bottom: 6px;
}

.sandbox-status {
  color: #F87171;
  font-weight: 600;
}

.sandbox-status.ok {
  color: #4ADE80;
}

.sandbox-pre {
  margin: 0;
  font-size: 12px;
  color: #CBD5E1;
  white-space: pre-wrap;
  font-family: ui-monospace, monospace;
}

/* 底部操作栏 */
.workspace-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 14px;
  margin-top: 14px;
  border-top: 1px solid #EAE6DC;
  flex-shrink: 0;
}

.footer-left-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.voice-record-btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 8px 14px;
  border-radius: 9px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #1B2026;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.voice-record-btn.recording {
  background: #FBECEB;
  border-color: #E2A8A5;
  color: #B4413C;
}

.rec-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #1F5A62;
}

.voice-record-btn.recording .rec-dot {
  background: #B4413C;
}

.foot-util-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 13px;
  border-radius: 9px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #464E57;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.foot-util-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.count-pill {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
  font-weight: 700;
}

.submit-primary-btn {
  height: 40px;
  padding: 0 22px;
  border-radius: 10px;
  font-size: 13px;
  font-weight: 600;
  background: #1F5A62;
  border-color: #1F5A62;
}

.submit-primary-btn:hover,
.submit-primary-btn:focus {
  background: #17464D;
  border-color: #17464D;
}

/* 抽屉与弹窗（书院统一浅色） */
.history-drawer-content {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.empty-history {
  padding: 40px 16px;
  text-align: center;
}

.empty-history-text {
  font-size: 13px;
  color: #646C75;
}

.drawer-turn-card {
  background: #F7F5F0;
  border: 1px solid #DDD8CD;
  border-radius: 12px;
  padding: 14px 16px;
}

.turn-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.turn-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.turn-num-tag {
  font-size: 11px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 6px;
  background: #1F5A62;
  color: #FFFFFF;
}

.turn-depth-tag {
  font-size: 11px;
  padding: 2px 7px;
  border-radius: 6px;
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  color: #555E68;
}

.turn-dim {
  font-size: 12px;
  font-weight: 600;
  color: #1B2026;
}

.turn-score-badge b {
  font-size: 14px;
  color: #1F5A62;
}

.drawer-qa-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 10px;
}

.qa-row {
  display: flex;
  gap: 8px;
  font-size: 13px;
  line-height: 1.6;
}

.qa-label {
  font-weight: 700;
  color: #646C75;
  flex-shrink: 0;
}

.qa-text.q { color: #1B2026; font-weight: 600; }
.qa-text.a { color: #1F5A62; }

.drawer-feedback-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.fb-block {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 8px;
  padding: 10px 12px;
}

.fb-block.standard {
  background: #EEF7F2;
  border-color: #CDE5D8;
}

.fb-title {
  font-size: 11px;
  font-weight: 700;
  color: #1F5A62;
  margin-bottom: 4px;
}

.fb-block.standard .fb-title {
  color: #2E7D5B;
}

.fb-body {
  font-size: 12px;
  color: #464E57;
  line-height: 1.6;
  white-space: pre-wrap;
}

/* 塔菲对谈抽屉（浅色书院风） */
.taffy-chat-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  gap: 12px;
}

.taffy-profile-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  border-radius: 12px;
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
}

.profile-avatar {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  object-fit: cover;
  border: 1.5px solid #C2D9DB;
}

.profile-name {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 700;
  color: #1B2026;
}

.role-tag {
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
}

.profile-desc {
  font-size: 12px;
  color: #646C75;
  margin-top: 3px;
}

.quick-chips-wrapper {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.chip-item {
  font-size: 12px;
  padding: 5px 10px;
  border-radius: 999px;
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
  color: #464E57;
  cursor: pointer;
}

.chip-item:hover {
  border-color: #1F5A62;
  background: #E3EFEF;
  color: #1F5A62;
}

.chat-messages-box {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 4px 2px;
}

.chat-msg-row {
  display: flex;
  gap: 9px;
  max-width: 92%;
}

.chat-msg-row.candidate {
  align-self: flex-end;
  flex-direction: row-reverse;
}

.msg-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  overflow: hidden;
  background: #E3EFEF;
  color: #1F5A62;
  font-size: 11px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.msg-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.msg-sender {
  font-size: 11px;
  color: #7C848E;
  margin-bottom: 3px;
}

.chat-msg-row.candidate .msg-sender {
  text-align: right;
}

.msg-text {
  padding: 9px 12px;
  border-radius: 11px;
  font-size: 13px;
  line-height: 1.55;
  word-break: break-word;
}

.chat-msg-row.taffy .msg-text {
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
  color: #1B2026;
}

.chat-msg-row.candidate .msg-text {
  background: #1F5A62;
  color: #FFFFFF;
}

.msg-speak-link {
  margin-top: 4px;
  border: none;
  background: transparent;
  padding: 0;
  color: #1F5A62;
  font-size: 11px;
  cursor: pointer;
}

.chat-input-area {
  padding-top: 10px;
  border-top: 1px solid #EAE6DC;
}

.input-actions-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.input-hint {
  font-size: 11px;
  color: #7C848E;
}

.input-actions-bar .btn-group {
  display: flex;
  gap: 8px;
}

.tts-mode-selector {
  margin-bottom: 14px;
}

.gemini-test-msg {
  margin-left: 10px;
  font-size: 12px;
}

.gemini-test-msg.success { color: #2E7D5B; }
.gemini-test-msg.warning { color: #A86B22; }
.gemini-test-msg.error { color: #B4413C; }

@media (max-width: 1024px) {
  .studio-main {
    grid-template-columns: 1fr;
    overflow-y: auto;
  }
  .stage-rail {
    display: none;
  }
}
</style>
