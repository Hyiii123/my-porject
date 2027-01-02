<template>
  <div class="studio-room-root" :class="{ 'fullscreen-mode': isFullScreen }" v-loading="loading">
    <!-- ==================== 1. 顶部极简会议状态栏 ==================== -->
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
        <span class="stage-pill" :class="{ done: currentStage > 2, active: currentStage === 2 }">2 基础深挖</span>
        <span class="stage-sep">/</span>
        <span class="stage-pill" :class="{ active: currentStage === 3 }">
          3 项目与实战
          <span v-if="currentStage === 3" class="depth-inline">· {{ getDepthText(currentDepth) }}</span>
        </span>
      </nav>

      <div class="top-right">
        <span class="turn-timer-pill mono-num">
          第 {{ String(currentTurnNum).padStart(2, '0') }}/{{ String(sessionData.totalTurns || 20).padStart(2, '0') }} 轮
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
      </div>
    </header>

    <!-- ==================== 2. 1对1 面对面视频主舞台（考官全画幅 + 候选人右下角画中画） ==================== -->
    <main class="meeting-stage" :class="{ 'coding-split': answerMode === 'code' }">
      <!-- 主视频舞台：AI 主考官占满整个大框，候选人小窗悬浮在右下角 -->
      <section
        class="video-stage-main"
        :class="{ 'is-speaking': isInterviewerSpeaking, 'is-thinking': submittingAnswer || isGeminiThinking }"
      >
        <!-- 顶栏浮层：考官人设切换 + 场景标识 + 实时状态 -->
        <div class="tile-overlay-top">
          <div class="tile-top-left-group">
            <el-dropdown trigger="click" @command="handleSwitchPersona">
              <button type="button" class="tile-persona-pill" :class="{ photoreal: currentPersonaMeta.isPhotorealistic }">
                <img :src="currentPersonaMeta.avatar" :alt="currentPersonaMeta.name" class="pill-mini-avatar" />
                <span>{{ currentPersonaMeta.displayTitle }}</span>
                <span class="caret">▾</span>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item
                    v-for="p in personaList"
                    :key="p.value"
                    :command="p.value"
                  >
                    <div class="dropdown-persona-row">
                      <img :src="getPersonaAvatar(p.value)" :alt="p.name" class="dropdown-mini-avatar" />
                      <div class="dropdown-persona-info">
                        <span class="dp-name">{{ p.displayTitle }}</span>
                        <span class="dp-role">{{ p.role }}</span>
                      </div>
                    </div>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>

            <span v-if="currentPersonaMeta.isPhotorealistic || currentPersonaMeta.is3DModel || currentPersonaMeta.isLive2D" class="office-scene-pill" :class="{ 'light-studio': !currentPersonaMeta.isPhotorealistic }">
              <span class="hd-dot"></span>
              <span>{{ currentPersonaMeta.officeTag }} · {{ currentPersonaMeta.isLive2D ? 'Live2D 实时驱动' : (currentPersonaMeta.is3DModel ? '3D 实时驱动' : '2.5D 实时') }}</span>
            </span>
          </div>

          <span class="tile-state-pill" :class="[aiActivityState, { photoreal: currentPersonaMeta.isPhotorealistic }]">
            <span v-if="isInterviewerSpeaking" class="eq-bars active">
              <span></span><span></span><span></span>
            </span>
            <template v-if="submittingAnswer">正在评定并思考下一问…</template>
            <template v-else-if="isBargeInActive">已让出麦克风</template>
            <template v-else-if="isInterviewerSpeaking">正在提问</template>
            <template v-else-if="isRecording">专注倾听中</template>
            <template v-else-if="isGeminiThinking || isTaffyReplying">思考中</template>
            <template v-else>在线连线中</template>
          </span>
        </div>

        <!-- 轻量浮动提示条（顶部居中，不遮挡考官面部与底部字幕/小窗） -->
        <transition name="studio-fade">
          <div v-if="currentHintText" class="floating-banner hint">
            <div class="floating-banner-body">
              <span class="floating-tag">考官 Level {{ hintLevel }} 启发</span>
              <span class="floating-text">{{ currentHintText }}</span>
            </div>
            <button type="button" class="floating-close" @click="currentHintText = ''">&times;</button>
          </div>
        </transition>

        <transition name="studio-fade">
          <div v-if="showLastEvalBanner && latestEvaluatedTurn && !currentHintText" class="floating-banner eval">
            <div class="floating-banner-body">
              <span class="floating-tag eval">
                第 {{ latestEvaluatedTurn.turnNum }} 轮 · {{ latestEvaluatedTurn.turnScore ?? '-' }} 分
              </span>
              <span class="floating-text">{{ latestEvaluatedTurn.aiFeedback || '已记录本轮表现，继续下一轮交流。' }}</span>
            </div>
            <div class="floating-right">
              <button type="button" class="floating-link" @click="historyDrawerVisible = true">查看纪要</button>
              <button type="button" class="floating-close" @click="showLastEvalBanner = false">&times;</button>
            </div>
          </div>
        </transition>

        <!-- 主考官全画幅舞台 -->
        <div
          class="interviewer-canvas"
          :class="{ 'is-photoreal': currentPersonaMeta.isPhotorealistic, 'is-taffy-3d': selectedPersonaStyle === 'taffy' && !taffy3DFallback }"
          @click="handleCanvasClick"
        >
          <!-- 形象模式 1：永雏塔菲（Blender 3D 实时渲染舞台 + WebGL 异常平滑降级 3D 静态立绘） -->
          <div
            v-if="selectedPersonaStyle === 'taffy'"
            class="taffy-live-stage"
            :class="[aiActivityState, { 'is-speaking': isInterviewerSpeaking, 'is-interrupted': isBargeInActive, 'is-3d-live': !taffy3DFallback }]"
            @mousemove="handleTaffyMouseMove"
            @mouseleave="handleTaffyMouseLeave"
          >
            <Taffy3DStage
              v-if="!taffy3DFallback"
              ref="taffy3DRef"
              :model-url="currentPersonaMeta.modelUrl || '/avatar/taffy/v3/taffy_3d.glb?v=5'"
              :poster-url="currentPersonaMeta.posterUrl || '/avatar/taffy/v3/taffy_idle.webp?v=5'"
              :is-speaking="isInterviewerSpeaking"
              :is-listening="isRecording"
              :is-thinking="submittingAnswer || isGeminiThinking || isTaffyReplying"
              :is-interrupted="isBargeInActive"
              :mood="taffyMood"
              :mouth-shape="taffyMouthShape"
              @poke="handleAvatarBoxClick"
              @fallback="taffy3DFallback = true"
            />
            <div v-else class="taffy-model-wrapper" :style="taffyWrapperStyle">
              <img
                :src="currentTaffySprite"
                alt="永雏塔菲 3D"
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
                点击画面开启考官语音播放
              </div>
            </transition>
          </div>

          <!-- 形象模式 2：4 位 100% 原创自研 2.5D 半写实实时动态数字人（60fps 眨眼 / 口型同步 / 点头 / 凝视视差） -->
          <div
            v-else
            class="human-live-stage"
            :class="{
              'is-speaking': isInterviewerSpeaking,
              'is-listening': isRecording,
              'is-thinking': submittingAnswer || isGeminiThinking
            }"
          >
            <DigitalHumanStage
              ref="digitalHumanRef"
              :persona="currentPersonaMeta.value"
              :is-speaking="isInterviewerSpeaking"
              :is-listening="isRecording"
              :is-thinking="submittingAnswer || isGeminiThinking || isTaffyReplying"
              :is-interrupted="isBargeInActive"
            />

            <!-- 说话时微弱的声波光晕指示 -->
            <div v-if="isInterviewerSpeaking" class="human-voice-halo"></div>

            <transition name="studio-fade">
              <div
                v-if="audioAutoplayBlocked"
                class="unmute-pill"
                @click.stop="unlockAudioAndPlay"
              >
                点击画面开启考官语音播放
              </div>
            </transition>
          </div>
        </div>

        <!-- 左下角：双人面对面实时对话字幕（考官提问 + 我的实时口述，无文本输入框） -->
        <div class="dialogue-caption-dock">
          <!-- 上半区：考官当前提问 -->
          <div class="caption-interviewer-part">
            <div class="caption-meta-row">
              <span class="caption-speaker-tag">{{ currentDimension }} · {{ getDepthText(currentDepth) }}</span>
              <button
                type="button"
                class="caption-mini-btn"
                @click.stop="toggleTtsCurrentQuestion"
              >
                {{ isInterviewerSpeaking ? '暂停语音' : '重听提问' }}
              </button>
            </div>
            <div class="interviewer-question-line">
              {{ cleanQuestionText }}
            </div>
          </div>

          <!-- 下半条：候选人实时语音字幕 -->
          <div class="caption-candidate-part" :class="{ listening: isRecording }">
            <div class="caption-meta-row compact">
              <span class="caption-self-label" :class="{ active: isRecording }">
                <span v-if="isRecording" class="rec-live-dot"></span>
                <template v-if="submittingAnswer">正在将你的回答交给考官…</template>
                <template v-else-if="autoSubmitCountdown > 0">停顿 {{ autoSubmitCountdown }}s 后将自动交给考官</template>
                <template v-else-if="isRecording">我的实时语音{{ candidateWpm > 0 ? ` · ${candidateWpm} 字/分` : ' · 正在聆听' }}</template>
                <template v-else-if="currentAnswer">已记录口述（{{ currentAnswer.length }} 字）</template>
                <template v-else>我的语音字幕</template>
              </span>

              <div class="caption-inline-tools">
                <button
                  v-if="currentAnswer || interimTranscript"
                  type="button"
                  class="caption-mini-btn"
                  @click="handleClearSpeechAnswer"
                >
                  重说
                </button>
                <button
                  type="button"
                  class="caption-mini-btn"
                  :class="{ warn: Boolean(speechErrorHint) }"
                  @click="editDialogVisible = true"
                >
                  {{ speechErrorHint ? '语音受限·文字作答' : '文字作答' }}
                </button>
              </div>
            </div>

            <div class="candidate-caption-line">
              <template v-if="currentAnswer || interimTranscript">
                <span>{{ currentAnswer }}</span>
                <span v-if="interimTranscript" class="interim-inline"> {{ interimTranscript }}</span>
              </template>
              <span v-else-if="speechErrorHint" class="caption-placeholder warn">
                {{ speechErrorHint }}
              </span>
              <span v-else class="caption-placeholder">
                {{ isInterviewerSpeaking
                  ? '考官正在提问，听完后可直接开口回答，或随时发声插话。'
                  : (isRecording ? '请面对镜头自然口述，说完后点击下方「我说完了 · 交给考官」。' : '点击下方「开口回答」即可面对面语音交流。') }}
              </span>
            </div>
          </div>
        </div>

        <!-- 右下角悬浮小窗（PiP）：候选人实时摄像头画面 -->
        <aside
          class="candidate-pip-card"
          :class="{ 'is-listening': isRecording, 'is-talking': isRecording && (audioEnergy > 12 || Boolean(interimTranscript)) }"
        >
          <div class="pip-top-bar">
            <div class="pip-ident">
              <span>我</span>
              <span class="cam-source-tag" :class="{ virtual: isVirtualVideo }">
                {{ isVirtualVideo ? '虚拟' : '实景' }}
              </span>
              <button
                v-if="isVirtualVideo"
                type="button"
                class="tile-reconnect-btn"
                :disabled="reconnectingMedia"
                @click="reconnectPhysicalCamera"
              >
                {{ reconnectingMedia ? '连接中…' : '连真实镜头' }}
              </button>
            </div>

            <div class="pip-vu-pill" :class="{ muted: !micActive }">
              <template v-if="!micActive">
                <span>已静音</span>
              </template>
              <div v-else class="mini-vu-bars">
                <span
                  v-for="i in 5"
                  :key="i"
                  class="mini-vu-bar"
                  :class="{ active: isRecording || audioEnergy > 10 }"
                  :style="{ height: Math.max(4, Math.min(13, getDynamicBarHeight(i) * 0.5)) + 'px' }"
                ></span>
              </div>
            </div>
          </div>

          <div class="candidate-canvas">
            <video
              ref="candidateVideoRef"
              autoplay
              playsinline
              muted
              class="candidate-video-elem"
              :class="{ 'stream-hidden': !cameraActive, 'is-mirror': !isVirtualVideo }"
            ></video>
            <div v-if="!cameraActive" class="camera-off-stage">
              <div class="camera-off-avatar">我</div>
              <button type="button" class="camera-reopen-btn" @click="toggleCamera">开启镜头</button>
            </div>
          </div>
        </aside>
      </section>

      <!-- 可选右侧白板：仅在点击「手撕白板」时滑出 -->
      <section v-if="answerMode === 'code'" class="coding-whiteboard-panel">
        <header class="whiteboard-head">
          <div class="whiteboard-title-wrap">
            <span class="whiteboard-badge">算法手撕白板</span>
            <span class="whiteboard-sub">{{ currentDimension }}</span>
          </div>
          <div class="whiteboard-head-actions">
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
            <button type="button" class="wb-ghost-btn" @click="resetLiveCode">重置模板</button>
            <button type="button" class="wb-ghost-btn" @click="answerMode = 'voice'">返回面对面</button>
          </div>
        </header>

        <div class="whiteboard-problem-bar">
          {{ cleanQuestionText }}
        </div>

        <textarea
          v-model="liveCode"
          class="studio-code-textarea"
          spellcheck="false"
          placeholder="在此编写核心算法或系统组件代码..."
        ></textarea>

        <div v-if="liveSandboxResult || liveSandboxTesting" class="sandbox-result-box">
          <div class="sandbox-res-head">
            <span>静态语法模拟结果</span>
            <span v-if="liveSandboxResult" class="sandbox-status" :class="{ ok: liveSandboxResult.status === 'SUCCESS' }">
              {{ liveSandboxResult.status }}
              <template v-if="liveSandboxResult.executionTimeMs"> · {{ liveSandboxResult.executionTimeMs }}ms</template>
            </span>
          </div>
          <pre class="sandbox-pre"><code>{{ liveSandboxResult?.stdout || liveSandboxResult?.stderr || '静态语法模拟检查中...' }}</code></pre>
        </div>

        <footer class="whiteboard-footer">
          <el-button size="default" class="code-run-btn" :loading="liveSandboxTesting" @click="testRunSandbox">
            静态模拟试跑
          </el-button>
          <el-button
            type="primary"
            class="submit-primary-btn"
            :loading="submittingAnswer"
            :disabled="isCompleted"
            @click="handleInterviewCodeSubmit"
          >
            提交代码评测
          </el-button>
        </footer>
      </section>
    </main>

    <!-- ==================== 3. 底部视频会议控制坞 ==================== -->
    <footer class="meeting-dock">
      <!-- 左侧：硬件音视频控制 -->
      <div class="dock-group dock-left">
        <button
          type="button"
          class="dock-btn"
          :class="{ danger: !micActive }"
          @click="toggleMic"
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <template v-if="micActive">
              <path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z" />
              <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
              <line x1="12" y1="19" x2="12" y2="22" />
            </template>
            <template v-else>
              <line x1="1" y1="1" x2="23" y2="23" />
              <path d="M9 9v3a3 3 0 0 0 5.12 2.12M15 9.34V5a3 3 0 0 0-5.94-.6" />
              <path d="M17 16.95A7 7 0 0 1 5 12v-2m14 0v2a7 7 0 0 1-.11 1.23" />
              <line x1="12" y1="19" x2="12" y2="22" />
            </template>
          </svg>
          <span>{{ micActive ? '静音' : '已静音' }}</span>
        </button>

        <button
          type="button"
          class="dock-btn"
          :class="{ danger: !cameraActive }"
          @click="toggleCamera"
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <template v-if="cameraActive">
              <polygon points="23 7 16 12 23 17 23 7" />
              <rect x="1" y="5" width="15" height="14" rx="2" ry="2" />
            </template>
            <template v-else>
              <path d="M16 16v1a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2h2m5.66 0H14a2 2 0 0 1 2 2v3.34l1 1L23 7v10" />
              <line x1="1" y1="1" x2="23" y2="23" />
            </template>
          </svg>
          <span>{{ cameraActive ? '关镜头' : '开镜头' }}</span>
        </button>

        <button
          type="button"
          class="dock-btn"
          :class="{ active: autoTurnEnabled }"
          title="开启后，说完停顿约 4 秒将自动把发言交给考官"
          @click="toggleAutoTurn"
        >
          <span class="auto-dot" :class="{ on: autoTurnEnabled }"></span>
          <span>{{ autoTurnEnabled ? '自动接话：开' : '自动接话' }}</span>
        </button>

        <button
          type="button"
          class="dock-btn rec-archive-btn"
          :class="{ recording: isArchivingAudio }"
          :disabled="uploadingRecording"
          :title="isArchivingAudio ? '已默认开启全程永久录音，点击可提前停止并保存至服务器' : '重新开启全程永久录音（进入考场默认自动开启，交卷自动存档）'"
          @click="toggleSessionRecording"
        >
          <span class="archive-rec-dot" :class="{ on: isArchivingAudio }"></span>
          <span class="mono-num" v-if="uploadingRecording">保存中…</span>
          <span class="mono-num" v-else-if="isArchivingAudio">录音中 {{ formatTimer(archiveRecSeconds) }} · 保存</span>
          <span v-else>录音{{ savedSessionRecordings.length > 0 ? ` (${savedSessionRecordings.length})` : '' }}</span>
        </button>
      </div>

      <!-- 中央：自然对话核心动作钮（面对面发言控制） -->
      <div class="dock-group dock-center">
        <template v-if="isInterviewerSpeaking">
          <button
            type="button"
            class="dock-primary-btn barge"
            :disabled="isCompleted"
            @click="triggerManualBargeIn"
          >
            <span class="pulse-ring"></span>
            <span>插话回答</span>
          </button>
        </template>

        <template v-else-if="hasSpokenContent">
          <button
            type="button"
            class="dock-secondary-btn"
            :class="{ recording: isRecording }"
            :disabled="submittingAnswer || isCompleted"
            @click="isRecording ? stopSpeechRecordingOnly() : startSpeechRecording()"
          >
            {{ isRecording ? '暂停收音' : '继续补充' }}
          </button>
          <button
            type="button"
            class="dock-primary-btn finish-turn"
            :disabled="submittingAnswer || isCompleted"
            @click="handleSubmitAnswer"
          >
            <span>{{ submittingAnswer ? '考官正在思考…' : '我说完了 · 交给考官' }}</span>
          </button>
        </template>

        <template v-else-if="isRecording">
          <button
            type="button"
            class="dock-primary-btn listening"
            :disabled="isCompleted"
            @click="stopSpeechRecordingOnly"
          >
            <span class="rec-live-dot"></span>
            <span>正在聆听，请直接开口说话（点击暂停）</span>
          </button>
        </template>

        <template v-else>
          <button
            type="button"
            class="dock-primary-btn"
            :disabled="submittingAnswer || isCompleted"
            @click="startSpeechRecording"
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z" />
              <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
            </svg>
            <span>开口回答</span>
          </button>
        </template>
      </div>

      <!-- 右侧：面试辅助工具 + 挂断结束 -->
      <div class="dock-group dock-right">
        <el-dropdown trigger="click" @command="fetchSocraticHint">
          <button type="button" class="dock-btn" :disabled="hintLoading">
            <span>{{ hintLoading ? '启发中…' : '思路启发' }}</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="1">Level 1 · 核心思路与选型启发</el-dropdown-item>
              <el-dropdown-item command="2">Level 2 · 边界用例与异常防御</el-dropdown-item>
              <el-dropdown-item command="3">Level 3 · 结构微调与复杂度优化</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <button
          type="button"
          class="dock-btn"
          :class="{ active: answerMode === 'code', 'suggest-code': isCodingTurn && answerMode !== 'code' }"
          @click="answerMode = answerMode === 'code' ? 'voice' : 'code'"
        >
          <span>{{ answerMode === 'code' ? '关闭白板' : '手撕白板' }}</span>
          <span v-if="isCodingTurn && answerMode !== 'code'" class="suggest-dot"></span>
        </button>

        <button type="button" class="dock-btn" @click="historyDrawerVisible = true">
          <span>考情纪要</span>
          <span v-if="answeredTurnsCount > 0" class="count-pill mono-num">{{ answeredTurnsCount }}</span>
        </button>

        <button type="button" class="dock-btn" @click="taffyChatVisible = true">
          <span>自由对谈</span>
          <span v-if="hasUnreadTaffyMsg" class="unread-dot-inline"></span>
        </button>

        <button type="button" class="dock-btn" @click="geminiDialogVisible = true">
          <span>语音设置</span>
        </button>

        <button type="button" class="dock-hangup-btn" @click="handleFinishInterview">
          结束面试
        </button>
      </div>
    </footer>

    <!-- ==================== 3. 往轮考情纪要抽屉（书院浅色） ==================== -->
    <el-drawer
      v-model="historyDrawerVisible"
      title="本场考情纪要与标杆复盘"
      direction="rtl"
      size="520px"
      class="studio-drawer"
    >
      <div class="history-drawer-content">
        <!-- 本场永久录音归档 -->
        <div class="drawer-rec-card">
          <div class="drawer-rec-head">
            <span class="drawer-rec-title">本场永久录音 ({{ savedSessionRecordings.length }})</span>
            <button
              type="button"
              class="drawer-rec-toggle"
              :class="{ recording: isArchivingAudio }"
              :disabled="uploadingRecording"
              @click="toggleSessionRecording"
            >
              {{ uploadingRecording ? '上传保存中…' : (isArchivingAudio ? `停止并保存 (${formatTimer(archiveRecSeconds)})` : '开始新录音') }}
            </button>
          </div>
          <div v-if="savedSessionRecordings.length === 0" class="drawer-rec-empty">
            当前暂无已落盘分段；进入考场后已默认开启全程永久录音，交卷或离开考场时将自动永久归档至面试宝典与报告页。
          </div>
          <div v-else class="drawer-rec-list">
            <div v-for="rec in savedSessionRecordings" :key="rec.id" class="drawer-rec-item">
              <div class="drawer-rec-row">
                <div class="drawer-rec-meta">
                  <span class="dr-name">{{ rec.title || '面试录音' }}</span>
                  <span class="dr-sub mono-num">{{ formatTimer(rec.durationSeconds) }} · {{ formatRecSize(rec.fileSize) }}</span>
                </div>
                <div class="drawer-rec-actions">
                  <button type="button" class="dr-btn primary" @click="playDrawerRecording(rec)">
                    {{ loadingDrawerAudioId === String(rec.id) ? '载入…' : '播放' }}
                  </button>
                  <button type="button" class="dr-btn" @click="downloadDrawerRecording(rec)">下载</button>
                  <button type="button" class="dr-btn danger" @click="removeDrawerRecording(rec)">删除</button>
                </div>
              </div>
              <audio
                v-if="drawerAudioUrls[String(rec.id)]"
                :src="drawerAudioUrls[String(rec.id)]"
                controls
                class="drawer-rec-audio"
              ></audio>
            </div>
          </div>
        </div>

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
              <el-radio-group v-model="ttsConfig.engine" size="small" @change="handleTtsEngineChange">
                <el-radio-button label="zhiwen_cloud">智问云端原声</el-radio-button>
                <el-radio-button label="local_wasm">本地离线原声</el-radio-button>
                <el-radio-button label="browser">基础自然语音</el-radio-button>
                <el-radio-button label="fish_audio">Fish 自定义</el-radio-button>
              </el-radio-group>
            </div>

            <div v-if="ttsConfig.engine === 'zhiwen_cloud'">
              <el-alert
                title="已内置东雪莲 & 永雏塔菲 Sherpa-ONNX 专属双角色原声（中英混读，免填 Key）；陈明远/林致远自动匹配男声自然语音。并发达 90% 时将弹出排队/下载本地包/基础语音三选一。"
                type="success"
                :closable="false"
                show-icon
                style="margin-bottom: 14px;"
              />
              <el-form label-width="110px" size="default">
                <el-form-item label="实时并发水位">
                  <div style="display:flex;align-items:center;gap:10px;width:100%;">
                    <el-tag :type="ttsLoadState.loadPercent >= ttsLoadState.thresholdPercent ? 'warning' : 'success'" size="small">
                      {{ ttsLoadState.loadPercent }}%（{{ ttsLoadState.activeSessions }}/{{ ttsLoadState.maxSessions }}）
                    </el-tag>
                    <el-tag :type="ttsLoadState.available ? 'success' : 'info'" size="small">
                      {{ ttsLoadState.available ? '原声服务在线' : '检测中/离线' }}
                    </el-tag>
                    <el-button size="small" text @click="refreshTtsLoadStatus">刷新</el-button>
                  </div>
                </el-form-item>
                <el-form-item label="本地极速包">
                  <el-button size="small" type="primary" plain @click="handleStartLocalPackDownload">
                    {{ localPackState.cached ? '重新校验本地包（已缓存）' : `提前下载本地包（${formatPackSize(ttsLoadState.localPackSizeBytes)}）` }}
                  </el-button>
                  <el-button v-if="localPackState.cached" size="small" type="danger" text @click="handleClearLocalPack">
                    清理缓存
                  </el-button>
                </el-form-item>
                <el-form-item label="试听检测">
                  <el-button type="primary" plain @click="previewXiaoxiaoVoice">
                    试听当前考官原声
                  </el-button>
                </el-form-item>
              </el-form>
            </div>

            <div v-else-if="ttsConfig.engine === 'local_wasm'">
              <el-alert
                title="纯浏览器 WebAssembly 离线运行（下载一次永久秒开，完全不占云服务器 CPU、无需排队）。"
                type="success"
                :closable="false"
                show-icon
                style="margin-bottom: 14px;"
              />
              <el-form label-width="110px" size="default">
                <el-form-item label="缓存状态">
                  <el-tag :type="localPackState.cached ? 'success' : 'warning'" size="small">
                    {{ localPackState.cached ? `已缓存 (${localPackState.version || 'v1'})` : '尚未下载离线包' }}
                  </el-tag>
                  <span style="margin-left:8px;font-size:12px;color:#64748b;">
                    {{ formatPackSize(localPackState.sizeBytes || ttsLoadState.localPackSizeBytes) }}
                  </span>
                </el-form-item>
                <el-form-item v-if="localPackState.downloading" label="下载进度">
                  <div style="width:100%;">
                    <el-progress :percentage="localPackState.downloadPercent" :stroke-width="8" />
                    <div style="font-size:12px;color:#64748b;margin-top:4px;">{{ localPackState.statusText }}</div>
                  </div>
                </el-form-item>
                <el-form-item label="离线包管理">
                  <el-button size="small" type="primary" :loading="localPackState.downloading" @click="handleStartLocalPackDownload">
                    {{ localPackState.cached ? '校验 / 更新本地包' : '立即下载到本地浏览器' }}
                  </el-button>
                  <el-button v-if="localPackState.cached" size="small" type="danger" plain @click="handleClearLocalPack">
                    清理缓存
                  </el-button>
                </el-form-item>
                <el-form-item label="试听">
                  <el-button type="primary" plain :disabled="!localPackState.cached" @click="previewXiaoxiaoVoice">
                    试听本地原声
                  </el-button>
                </el-form-item>
              </el-form>
            </div>

            <div v-else-if="ttsConfig.engine === 'fish_audio'">
              <el-alert
                title="已预置“永雏塔菲”社区公开音色模型；留空 API Key 时自动静默回退至基础自然语音。"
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
                    placeholder="留空自动使用基础自然语音"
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
                title="纯本地浏览器语音合成（优先调用微软晓晓自然女声），零网络延迟、零下载。"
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
                    试听基础自然语音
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

    <!-- 文字作答 / 语音受限补充弹窗（始终可点击，保证静音或无麦克风环境下顺畅答题） -->
    <el-dialog v-model="editDialogVisible" title="文字作答 / 补充口述内容" width="min(520px, calc(100vw - 32px))" append-to-body class="studio-dialog">
      <el-input v-model="currentAnswer" type="textarea" :rows="5" resize="none" placeholder="若不方便开口或语音转写受限，可直接在此输入你的回答要点并交给考官..." />
      <template #footer>
        <el-button @click="editDialogVisible = false">关闭</el-button>
        <el-button type="primary" :loading="submittingAnswer" @click="editDialogVisible = false; handleSubmitAnswer()">
          交给考官
        </el-button>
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
          <img :src="currentPersonaMeta.avatar" class="profile-avatar" loading="lazy" :alt="currentPersonaMeta.shortName" />
          <div class="profile-info">
            <div class="profile-name">
              <span>{{ currentPersonaMeta.shortName }}</span>
              <span class="role-tag">{{ currentPersonaMeta.role }}</span>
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
              <img v-if="msg.role === 'taffy'" :src="currentPersonaMeta.avatar" loading="lazy" />
              <span v-else>我</span>
            </div>
            <div class="msg-bubble-wrap">
              <div class="msg-sender">{{ msg.role === 'taffy' ? currentPersonaMeta.shortName : '候选人' }}</div>
              <div class="msg-text">{{ msg.content }}</div>
              <div v-if="msg.role === 'taffy'" class="msg-actions">
                <button type="button" class="msg-speak-link" @click="speakQuestionText(msg.content)">朗读此条</button>
              </div>
            </div>
          </div>

          <div v-if="isTaffyReplying" class="chat-msg-row taffy replying">
            <div class="msg-avatar">
              <img :src="currentPersonaMeta.avatar" loading="lazy" />
            </div>
            <div class="msg-bubble-wrap">
              <div class="msg-sender">{{ currentPersonaMeta.shortName }}</div>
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

    <!-- 90% 并发弹性分流弹窗（等待云端原声 / 下载本地语音包 / 回退基础语音） -->
    <TtsOverloadModal
      v-model:visible="ttsOverloadModalVisible"
      :load-percent="ttsLoadState.loadPercent"
      :active-sessions="ttsLoadState.activeSessions"
      :max-sessions="ttsLoadState.maxSessions"
      :threshold-percent="ttsLoadState.thresholdPercent"
      :queue-position="ttsLoadState.queuePosition"
      :estimated-wait-sec="ttsLoadState.estimatedWaitSec"
      :pack-size-bytes="localPackState.sizeBytes || ttsLoadState.localPackSizeBytes"
      :local-cached="localPackState.cached"
      :waiting="ttsQueueWaiting"
      :downloading="localPackState.downloading"
      :download-percent="localPackState.downloadPercent"
      :download-status-text="localPackState.statusText"
      :error-msg="ttsOverloadError"
      @wait="handleChooseWaitCloudTts"
      @cancel-wait="handleCancelWaitCloudTts"
      @download-local="handleStartLocalPackDownload"
      @cancel-download="handleCancelLocalPackDownload"
      @fallback-basic="handleChooseBasicVoice"
    />
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getInterviewDetail,
  submitInterviewAnswer,
  submitInterviewCode,
  runInterviewSandbox,
  getInterviewHint,
  chatWithTaffy,
  finishInterview,
  uploadInterviewRecording,
  getInterviewRecordings,
  deleteInterviewRecording,
  fetchInterviewRecordingBlob,
  getTtsStatus,
  acquireTtsLease,
  heartbeatTtsLease,
  releaseTtsLease,
  fetchCloudTtsWav
} from '@/api/interview.js'
import {
  personaToSid,
  getLocalPackStatus,
  downloadLocalPack,
  clearLocalPack,
  ensureLocalWasmReady,
  synthesizeLocalWasm,
  splitTextIntoSpeechChunks,
  float32ToWavBlob
} from '@/utils/localWasmTts.js'
import TtsOverloadModal from '@/components/TtsOverloadModal.vue'
import { attachAudioLipSync } from '@/utils/audioLipSync.js'
import { createVirtualCameraStream } from '@/utils/virtualCamera.js'
import {
  acquireCandidateMedia,
  attachStreamToVideo,
  stopMediaStream,
  STORAGE_KEYS
} from '@/utils/mediaDevices.js'
import { INTERVIEW_PERSONAS, getPersonaByValue, getPersonaAvatar } from '@/utils/interviewPersonas.js'
import DigitalHumanStage from '@/components/DigitalHumanStage.vue'
import Taffy3DStage from '@/components/Taffy3DStage.vue'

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
const speechErrorHint = ref('')
const autoTurnEnabled = ref(false)
const autoSubmitCountdown = ref(0)
let autoTurnTimer = null
let autoTurnTickInterval = null
const showLastEvalBanner = ref(false)

// ==================== 面试永久录音归档（MediaRecorder + 后端持久卷） ====================
const isArchivingAudio = ref(false)
const uploadingRecording = ref(false)
const archiveRecSeconds = ref(0)
const savedSessionRecordings = ref([])
const drawerAudioUrls = reactive({})
const loadingDrawerAudioId = ref('')
let sessionMediaRecorder = null
let sessionRecClonedTrack = null
let sessionRecChunks = []
let sessionRecTimer = null
let sessionRecMimeType = 'audio/webm'
let userStoppedSessionRecording = false

const pickSupportedAudioMime = () => {
  if (typeof MediaRecorder === 'undefined') return ''
  const candidates = [
    'audio/webm;codecs=opus',
    'audio/webm',
    'audio/ogg;codecs=opus',
    'audio/mp4'
  ]
  for (const m of candidates) {
    try {
      if (MediaRecorder.isTypeSupported && MediaRecorder.isTypeSupported(m)) return m
    } catch (e) {}
  }
  return ''
}

const formatRecSize = (bytes) => {
  const b = Number(bytes) || 0
  if (b < 1024) return `${b} B`
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB`
  return `${(b / (1024 * 1024)).toFixed(2)} MB`
}

const cleanupSessionRecorderTracks = () => {
  if (sessionRecTimer) {
    clearInterval(sessionRecTimer)
    sessionRecTimer = null
  }
  if (sessionRecClonedTrack) {
    try { sessionRecClonedTrack.stop() } catch (e) {}
    sessionRecClonedTrack = null
  }
  sessionMediaRecorder = null
}

const startSessionRecording = async ({ auto = false } = {}) => {
  if (isArchivingAudio.value || uploadingRecording.value || isCompleted.value) return
  if (typeof MediaRecorder === 'undefined') {
    if (!auto) {
      ElMessage.warning('当前浏览器不支持录音功能，请使用新版 Chrome / Edge')
    }
    return
  }
  let realAudioTrack = candidateStream && candidateStream.getAudioTracks ? candidateStream.getAudioTracks()[0] : null
  if (!realAudioTrack || realAudioTrack.readyState !== 'live' || isVirtualAudio.value) {
    const hasHardwareApi = Boolean(navigator.mediaDevices && navigator.mediaDevices.getUserMedia)
    if (!auto && hasHardwareApi) {
      try {
        const savedAudioId = sessionStorage.getItem(STORAGE_KEYS.AUDIO_DEVICE_ID) || ''
        const audioStream = await navigator.mediaDevices.getUserMedia({
          audio: savedAudioId
            ? { deviceId: { ideal: savedAudioId }, echoCancellation: true, noiseSuppression: true }
            : { echoCancellation: true, noiseSuppression: true }
        })
        if (isRoomUnmounted) {
          stopMediaStream(audioStream)
          return
        }
        const newTrack = audioStream.getAudioTracks()[0]
        if (newTrack && newTrack.readyState === 'live') {
          if (candidateStream) {
            candidateStream.getAudioTracks().forEach(t => {
              try { candidateStream.removeTrack(t); t.stop() } catch (e) {}
            })
            candidateStream.addTrack(newTrack)
          } else {
            candidateStream = new MediaStream([newTrack])
          }
          isVirtualAudio.value = false
          micActive.value = true
          if (virtualAudioInterval) {
            clearInterval(virtualAudioInterval)
            virtualAudioInterval = null
          }
          bindCandidateAudioAnalyser(newTrack)
          realAudioTrack = newTrack
        }
      } catch (e) {
        console.warn('手动开启录音请求麦克风失败:', e)
      }
    }
    if (!realAudioTrack || realAudioTrack.readyState !== 'live' || isVirtualAudio.value) {
      if (!auto) {
        ElMessage.warning(
          hasHardwareApi
            ? '当前未连接物理麦克风或未授予麦克风权限，请允许权限后再开启永久录音'
            : '当前非 HTTPS 安全环境，浏览器禁止调用麦克风，请通过 HTTPS 访问考场开启永久录音'
        )
      }
      return
    }
  }
  try {
    sessionRecClonedTrack = realAudioTrack.clone()
    sessionRecClonedTrack.enabled = Boolean(micActive.value)
    const stream = new MediaStream([sessionRecClonedTrack])
    const mime = pickSupportedAudioMime()
    const options = mime ? { mimeType: mime, audioBitsPerSecond: 32000 } : { audioBitsPerSecond: 32000 }
    const recorder = new MediaRecorder(stream, options)
    sessionRecMimeType = recorder.mimeType || mime || 'audio/webm'
    sessionRecChunks = []
    archiveRecSeconds.value = 0

    recorder.ondataavailable = (evt) => {
      if (evt.data && evt.data.size > 0) {
        sessionRecChunks.push(evt.data)
      }
    }

    recorder.start(1000)
    sessionMediaRecorder = recorder
    isArchivingAudio.value = true
    userStoppedSessionRecording = false
    sessionRecTimer = setInterval(() => {
      archiveRecSeconds.value++
    }, 1000)
    ElMessage.success(
      auto
        ? '已默认开启本场全程永久录音，交卷或离开考场时自动存档'
        : '已开始面试永久录音，点击「保存」或结束面试时自动存档'
    )
  } catch (err) {
    cleanupSessionRecorderTracks()
    if (!auto) {
      ElMessage.error('启动录音失败：' + (err.message || '设备不支持'))
    } else {
      console.warn('自动启动面试永久录音失败:', err)
    }
  }
}

const stopAndSaveSessionRecording = async ({ quietIfEmpty = false } = {}) => {
  if (!isArchivingAudio.value || !sessionMediaRecorder) return null
  const recorder = sessionMediaRecorder
  const duration = Math.max(1, archiveRecSeconds.value)
  const mime = sessionRecMimeType || recorder.mimeType || 'audio/webm'

  isArchivingAudio.value = false
  if (sessionRecTimer) {
    clearInterval(sessionRecTimer)
    sessionRecTimer = null
  }

  const blob = await new Promise((resolve) => {
    let resolved = false
    const finish = () => {
      if (resolved) return
      resolved = true
      resolve(new Blob(sessionRecChunks, { type: mime.split(';')[0] || 'audio/webm' }))
    }
    recorder.onstop = finish
    try {
      if (recorder.state !== 'inactive') {
        recorder.stop()
      } else {
        finish()
      }
    } catch (e) {
      finish()
    }
    setTimeout(finish, 1800)
  })

  cleanupSessionRecorderTracks()
  sessionRecChunks = []

  if (!blob || blob.size < 256) {
    if (!quietIfEmpty) {
      ElMessage.warning('录音时长过短，未生成有效音频')
    }
    archiveRecSeconds.value = 0
    return null
  }

  const targetSessionId = sessionId || sessionData.value?.id
  if (!targetSessionId) {
    ElMessage.error('场次 ID 缺失，无法上传录音')
    return null
  }

  const ext = mime.includes('ogg') ? '.ogg' : (mime.includes('mp4') ? '.m4a' : '.webm')
  const fileName = `interview_${targetSessionId}_${Date.now()}${ext}`
  const formData = new FormData()
  formData.append('file', blob, fileName)
  formData.append('durationSeconds', String(duration))
  const nextIndex = savedSessionRecordings.value.length + 1
  const jobTitle = (sessionData.value?.targetJob || '模拟面试').slice(0, 24)
  formData.append('title', `${jobTitle} · 录音 #${nextIndex}`)
  formData.append('sourceType', 'mic')

  uploadingRecording.value = true
  try {
    const res = await uploadInterviewRecording(targetSessionId, formData)
    if (res && res.code === 200 && res.data) {
      savedSessionRecordings.value = [res.data, ...savedSessionRecordings.value]
      ElMessage.success(`录音已永久保存（${formatTimer(duration)}，可在「我的面试」或报告页回听）`)
      return res.data
    }
    ElMessage.error(res?.msg || '上传录音失败')
    return null
  } catch (err) {
    ElMessage.error('上传录音失败：' + (err.message || '网络异常'))
    return null
  } finally {
    uploadingRecording.value = false
    archiveRecSeconds.value = 0
  }
}

const toggleSessionRecording = () => {
  if (isArchivingAudio.value) {
    userStoppedSessionRecording = true
    stopAndSaveSessionRecording()
  } else {
    userStoppedSessionRecording = false
    startSessionRecording({ auto: false })
  }
}

const playDrawerRecording = async (rec) => {
  const rid = String(rec.id)
  loadingDrawerAudioId.value = rid
  try {
    if (drawerAudioUrls[rid]) {
      URL.revokeObjectURL(drawerAudioUrls[rid])
      delete drawerAudioUrls[rid]
    }
    const blob = await fetchInterviewRecordingBlob(rec.id)
    drawerAudioUrls[rid] = URL.createObjectURL(blob)
  } catch (err) {
    ElMessage.error(err.message || '载入录音失败')
  } finally {
    loadingDrawerAudioId.value = ''
  }
}

const downloadDrawerRecording = async (rec) => {
  try {
    const blob = await fetchInterviewRecordingBlob(rec.id, { download: true })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    const ext = rec.fileName && rec.fileName.includes('.') ? rec.fileName.slice(rec.fileName.lastIndexOf('.')) : '.webm'
    a.href = url
    a.download = `${(rec.title || '面试录音').replace(/[\\/:*?"<>|]+/g, '_')}${ext}`
    document.body.appendChild(a)
    a.click()
    a.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (err) {
    ElMessage.error(err.message || '下载录音失败')
  }
}

const removeDrawerRecording = async (rec) => {
  try {
    await ElMessageBox.confirm(`确定删除录音「${rec.title || '面试录音'}」吗？`, '删除录音', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
    const res = await deleteInterviewRecording(rec.id)
    if (res && res.code === 200) {
      const rid = String(rec.id)
      if (drawerAudioUrls[rid]) {
        URL.revokeObjectURL(drawerAudioUrls[rid])
        delete drawerAudioUrls[rid]
      }
      savedSessionRecordings.value = savedSessionRecordings.value.filter(r => String(r.id) !== rid)
      ElMessage.success('录音已删除')
    }
  } catch (e) {}
}

const handleBeforeUnload = (e) => {
  if (isArchivingAudio.value) {
    e.preventDefault()
    e.returnValue = '当前有未保存的面试录音，关闭页面可能丢失，确定离开吗？'
  }
}

const clearAutoTurnTimers = () => {
  if (autoTurnTimer) {
    clearTimeout(autoTurnTimer)
    autoTurnTimer = null
  }
  if (autoTurnTickInterval) {
    clearInterval(autoTurnTickInterval)
    autoTurnTickInterval = null
  }
  autoSubmitCountdown.value = 0
}

const toggleAutoTurn = () => {
  autoTurnEnabled.value = !autoTurnEnabled.value
  clearAutoTurnTimers()
  showNotice(
    autoTurnEnabled.value
      ? '已开启自动接话：说完停顿约 4 秒后自动交给考官'
      : '已切换为手动接话：说完后点击「我说完了」即可交给考官',
    'info'
  )
}

const scheduleAutoTurnIfNeeded = () => {
  clearAutoTurnTimers()
  if (!autoTurnEnabled.value || !isRecording.value || submittingAnswer.value || isCompleted.value) return
  const spoken = (currentAnswer.value + ' ' + interimTranscript.value).trim()
  if (spoken.length < 8) return

  autoSubmitCountdown.value = 4
  autoTurnTickInterval = setInterval(() => {
    if (autoSubmitCountdown.value > 1) {
      autoSubmitCountdown.value--
    } else if (autoTurnTickInterval) {
      clearInterval(autoTurnTickInterval)
      autoTurnTickInterval = null
    }
  }, 1000)

  autoTurnTimer = setTimeout(() => {
    clearAutoTurnTimers()
    if (autoTurnEnabled.value && !submittingAnswer.value && !isCompleted.value) {
      handleSubmitAnswer()
    }
  }, 4000)
}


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
const digitalHumanRef = ref(null)
const taffy3DRef = ref(null)
const taffy3DFallback = ref(false)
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
    const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
    return isTaffy ? '🎀 考官永雏塔菲:' : `考官 ${currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}:`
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

// 3D 永雏塔菲兜底静态立绘（Blender 3D 渲染 WebP，供 WebGL 降级场景使用）
const TAFFY_SPRITES = {
  idle: '/avatar/taffy/v3/taffy_idle.webp?v=4',
  speaking: '/avatar/taffy/v3/taffy_active.webp?v=4',
  active: '/avatar/taffy/v3/taffy_active.webp?v=4',
  cheer: '/avatar/taffy/v3/taffy_cheer.webp?v=4',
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

let detachActiveAudioLipSync = null
let isAudioLipSyncActive = false

const pushAudioLipSync = (level = 0, vowel = 'closed', active = false) => {
  isAudioLipSyncActive = Boolean(active)
  if (digitalHumanRef.value && typeof digitalHumanRef.value.setAudioLevel === 'function') {
    digitalHumanRef.value.setAudioLevel(level, vowel, active)
  }
  if (taffy3DRef.value && typeof taffy3DRef.value.setAudioLevel === 'function') {
    taffy3DRef.value.setAudioLevel(level, vowel, active)
  }
  if (active) {
    if (!isInterviewerSpeaking.value || level < 0.09) {
      taffyMouthShape.value = 'closed'
    } else if (level < 0.36) {
      taffyMouthShape.value = 'half'
    } else if (vowel === 'o' || vowel === 'u') {
      taffyMouthShape.value = 'o'
    } else {
      taffyMouthShape.value = 'open'
    }
  } else if (!isInterviewerSpeaking.value) {
    taffyMouthShape.value = 'closed'
  }
}

const clearAudioLipSync = () => {
  if (detachActiveAudioLipSync) {
    const fn = detachActiveAudioLipSync
    detachActiveAudioLipSync = null
    try { fn() } catch (e) {}
  } else {
    pushAudioLipSync(0, 'closed', false)
  }
  isAudioLipSyncActive = false
}

const stopTaffyLipSync = () => {
  if (taffyLipSyncInterval) {
    clearInterval(taffyLipSyncInterval)
    taffyLipSyncInterval = null
  }
  taffyMouthShape.value = 'closed'
}

const startTaffyLipSync = () => {
  stopTaffyLipSync()
  if (isAudioLipSyncActive) return
  // 2D 立绘兜底口型节拍（仅在无音频流分析器时启用，220ms 自然正常语速节奏）
  const sequence = ['half', 'open', 'half', 'o', 'half', 'closed']
  let idx = 0
  taffyMouthShape.value = sequence[0]
  taffyLipSyncInterval = setInterval(() => {
    if (!isInterviewerSpeaking.value || isAudioLipSyncActive) {
      stopTaffyLipSync()
      return
    }
    idx++
    taffyMouthShape.value = sequence[idx % sequence.length]
  }, 220)
}

const triggerMouthAnimationTest = () => {
  stopAllTts()
  const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
  const testText = isTaffy
    ? '你好呀！我是你的主考官永雏塔菲，说话口型张合动画与实时语音测试一切正常喵~！'
    : `你好，我是今天的面试官${currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}，当前口型同步与语音播放一切正常。`
  currentSpeechText.value = testText
  // 严格等真实声音开始播放后再张嘴，合成/缓冲期间保持闭口
  speakQuestionText(testText)
  ElMessage.success(`✨ 正在播放 ${currentPersonaMeta.value.name} 说话口型动效与语音测试`)
}

const unlockAudioAndPlay = () => {
  audioAutoplayBlocked.value = false
  const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
  const fallbackHello = isTaffy
    ? '你好呀！我是你的主考官永雏塔菲！'
    : `你好，我是今天的面试官${currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}。`
  const textToSpeak = currentSpeechText.value || currentTurn.value?.question || fallbackHello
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

const handleCanvasClick = () => {
  // 3D 塔菲模式下，由 Taffy3DStage 精准区分拖拽旋转与点击戳一戳，避免松手拖拽误触发点击台词
  if (selectedPersonaStyle.value === 'taffy' && !taffy3DFallback.value) {
    if (audioAutoplayBlocked.value) {
      unlockAudioAndPlay()
    }
    return
  }
  handleAvatarBoxClick()
}

const handleAvatarBoxClick = () => {
  if (audioAutoplayBlocked.value) {
    unlockAudioAndPlay()
  } else if (!isInterviewerSpeaking.value) {
    const replies = currentPersonaMeta.value.clickReplies || ['请放松深呼吸，专注展现你的真实技术实力。']
    const randomReply = replies[Math.floor(Math.random() * replies.length)]
    taffyMood.value = 'active'
    setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 2800)
    currentSpeechText.value = randomReply
    speakQuestionText(randomReply)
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
      const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
      ElMessage.info(`🎙️ ${isTaffy ? '塔菲' : currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}正在听你说话，请讲...`)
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

  const activeStyle = selectedPersonaStyle.value || 'taffy'
  const isTaffyPersona = activeStyle === 'taffy'
  const personaDisplay = currentPersonaMeta.value.displayTitle || currentPersonaMeta.value.name
  const sysPrompt = isTaffyPersona
    ? `你现在是B站知名虚拟主播“永雏塔菲”，在本次在线教育技术面试中担任AI二次元主考官。
当前面试上下文：
- 当前考题：${currentTurn.value?.question || '暂无'}
- 当前考核维度：${currentDimension.value}

你的性格特点与互动准则：
1. 萌系、机智、傲娇，口语化，略带一点点毒舌与俏皮，喜欢在句尾加口癖“喵~”、“喵！”、“诶嘿~”。
2. 虽然是二次元主播，但你拥有大厂资深架构师级技术底蕴（Java、微服务、高并发、算法与分布式系统）。
3. 说话风格简洁口语化，适合即时语音朗读（每次回答严格控制在1~3句话，30~80字以内，绝对不要输出Markdown多级标题、长列表或冗长代码块）。
4. 可以在回答开头附带情绪标签以驱动立绘：[CHEER]（赞许鼓励/开心）、[SURPRISED]（惊讶/质疑）、[THINK]（严肃思考）。`
    : `你现在是“${personaDisplay}”，在本次在线教育技术面试中担任主考官。
当前面试上下文：
- 当前考题：${currentTurn.value?.question || '暂无'}
- 当前考核维度：${currentDimension.value}

你的互动准则：
1. 严格保持专业面试官身份与口吻，绝不使用任何卖萌语气或“喵”等二次元口癖。
2. 说话简洁口语化，适合即时语音朗读（每次回答严格控制在1~3句话，30~80字以内，绝对不要输出Markdown多级标题、长列表或冗长代码块）。
3. 可以在回答开头附带情绪标签：[CHEER]（赞许鼓励）、[SURPRISED]（追问/重点提示）、[THINK]（严肃思考）。`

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
    !/^https?:\/\/(127\.0\.0\.1|localhost)(:\d+)?(\/|$)/i.test(geminiConfig.endpoint.trim()) &&
    geminiConfig.apiKey &&
    geminiConfig.apiKey.trim()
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
        personaStyle: activeStyle,
        message: cleanPrompt,
        currentQuestion: currentTurn.value?.question || '',
        currentDimension: currentDimension.value || '',
        history: taffyChatMessages.value.slice(-7, -1).map(m => ({
          role: m.role === 'taffy' ? 'taffy' : 'candidate',
          content: m.content
        }))
      })
      if (!res || (res.code !== undefined && res.code !== 200)) {
        throw new Error(res?.msg || '考官实时对谈接口返回异常')
      }
      const payload = res?.data || res || {}
      reply = payload.reply || ''
      if (payload.mood) {
        applyTaffyMood(payload.mood)
      }
    }

    if (!reply) {
      reply = isTaffyPersona ? '塔菲走神了喵，请再说一遍吧~' : '刚才没有听清，可以再简要复述一遍吗？'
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
    console.warn('AI 实时对谈异常，启用考官人格兜底:', err)
    const qLower = cleanPrompt.toLowerCase()
    let fallbackReply
    if (isTaffyPersona) {
      fallbackReply = '本考官听清楚啦！这道题关键在于时空复杂度的权衡，不妨先从哈希表缓存或者双指针想一想喵~'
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
    } else {
      fallbackReply = '我听清楚了。这道题的关键在于时空复杂度与工程边界的权衡，可以先梳理核心数据结构和主干链路。'
      if (qLower.includes('夸') || qLower.includes('棒') || qLower.includes('怎么样')) {
        taffyMood.value = 'cheer'
        setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
        fallbackReply = '刚才的表述层次清晰、重点明确。如果再补充具体的量级指标与异常兜底设计，会更有说服力。'
      } else if (qLower.includes('介绍') || qLower.includes('谁')) {
        taffyMood.value = 'cheer'
        setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
        fallbackReply = `你好，我是今天的面试官${personaDisplay}，我们将围绕你的技术深度与工程判断展开交流。`
      } else if (qLower.includes('放水') || qLower.includes('手下留情')) {
        taffyMood.value = 'active'
        setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
        fallbackReply = '我们还是按标准严格考核，这样给你的反馈最有参考价值。放松心态，把真实思考讲清楚即可。'
      } else if (qLower.includes('茶') || qLower.includes('水') || qLower.includes('歇') || qLower.includes('累') || qLower.includes('休息')) {
        taffyMood.value = 'cheer'
        setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 4000)
        fallbackReply = '没问题，喝口水调整一下呼吸，准备好后我们继续。'
      } else if (qLower.includes('边界') || qLower.includes('坑') || qLower.includes('并发')) {
        fallbackReply = '重点关注高并发穿透、空指针、整数溢出与分布式死锁。如果上游网络瞬时重试，你的接口如何保证幂等？'
      } else if (qLower.includes('追问') || qLower.includes('挑战') || qLower.includes('刁钻')) {
        fallbackReply = '那深入一步：如果当前单表数据量突增至3亿，且要求P99延迟低于15ms，你会如何设计多级缓存和分库分表方案？'
      } else if (qLower.includes('思路') || qLower.includes('提示') || qLower.includes('启发')) {
        fallbackReply = '给你一个切入点：先看输入规模和重复计算点，评估哈希索引、缓存或滑动窗口能否把瓶颈降下来。'
      }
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
      e.target.src = '/avatar/taffy/v3/taffy_idle.webp?v=5'
    } else if (e.target.dataset.retried === '1') {
      e.target.dataset.retried = '2'
      e.target.src = '/avatar/taffy/v2/taffy_idle.webp'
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
  engine: 'zhiwen_cloud', // 'zhiwen_cloud' | 'local_wasm' | 'browser' | 'fish_audio'
  fishEndpoint: 'https://api.fish.audio/v1/tts',
  fishApiKey: '',
  fishReferenceId: '55b28b196e1c4fff9a55cd32a46eff25', // 永雏塔菲标准模型ID
  fishLatency: 'balanced'
})
const ttsOverloadModalVisible = ref(false)
const ttsQueueWaiting = ref(false)
const ttsOverloadError = ref('')
let ttsWaitPollTimer = null
let ttsLeaseHeartbeatTimer = null
let localDownloadAbortController = null
let pendingSpeechAfterModal = ''
const ttsLoadState = reactive({
  enabled: true,
  available: false,
  activeSessions: 0,
  maxSessions: 12,
  loadPercent: 0,
  thresholdPercent: 90,
  overloaded: false,
  hasLease: false,
  queuePosition: 0,
  estimatedWaitSec: 12,
  localPackSizeBytes: 0,
  localPackManifestUrl: '/tts-models/manifest.json'
})
const localPackState = reactive({
  supported: true,
  cached: false,
  ready: false,
  version: '',
  sizeBytes: 0,
  downloading: false,
  downloadPercent: 0,
  statusText: ''
})

const formatPackSize = (bytes) => {
  const n = Number(bytes || 0)
  if (!n) return '约 70–95 MB'
  return `${(n / 1048576).toFixed(1)} MB`
}

const refreshLocalPackState = async () => {
  const st = await getLocalPackStatus(ttsLoadState.localPackManifestUrl)
  localPackState.supported = Boolean(st.supported)
  localPackState.cached = Boolean(st.cached)
  localPackState.ready = Boolean(st.ready)
  localPackState.version = st.version || ''
  localPackState.sizeBytes = Number(st.sizeBytes || 0)
}

const refreshTtsLoadStatus = async () => {
  try {
    const res = await getTtsStatus(sessionId || sessionData.value?.id)
    const d = res?.data || res || {}
    if (d && typeof d === 'object') {
      Object.assign(ttsLoadState, {
        enabled: d.enabled !== false,
        available: Boolean(d.available),
        activeSessions: Number(d.activeSessions || 0),
        maxSessions: Number(d.maxSessions || 20),
        loadPercent: Number(d.loadPercent || 0),
        thresholdPercent: Number(d.thresholdPercent || 90),
        overloaded: Boolean(d.overloaded),
        hasLease: Boolean(d.hasLease),
        queuePosition: Number(d.queuePosition || 0),
        estimatedWaitSec: Number(d.estimatedWaitSec || 12),
        localPackSizeBytes: Number(d.localPackSizeBytes || ttsLoadState.localPackSizeBytes || 0),
        localPackManifestUrl: d.localPackManifestUrl || '/tts-models/manifest.json'
      })
    }
  } catch (e) {}
}

const stopTtsLeaseTimers = () => {
  if (ttsWaitPollTimer) {
    clearInterval(ttsWaitPollTimer)
    ttsWaitPollTimer = null
  }
  if (ttsLeaseHeartbeatTimer) {
    clearInterval(ttsLeaseHeartbeatTimer)
    ttsLeaseHeartbeatTimer = null
  }
  ttsQueueWaiting.value = false
}

const startTtsLeaseHeartbeat = () => {
  if (ttsLeaseHeartbeatTimer) clearInterval(ttsLeaseHeartbeatTimer)
  ttsLeaseHeartbeatTimer = setInterval(() => {
    if (ttsConfig.engine !== 'zhiwen_cloud' || isCompleted.value) return
    heartbeatTtsLease(sessionId || sessionData.value?.id).then((res) => {
      const d = res?.data || res || {}
      if (d && typeof d.loadPercent === 'number') {
        ttsLoadState.loadPercent = d.loadPercent
        ttsLoadState.activeSessions = Number(d.activeSessions || 0)
      }
    }).catch(() => {})
  }, 30000)
}

const openOverloadModal = (payload, pendingText = '') => {
  if (payload && typeof payload === 'object') {
    ttsLoadState.loadPercent = Number(payload.loadPercent ?? ttsLoadState.loadPercent ?? 90)
    ttsLoadState.activeSessions = Number(payload.activeSessions ?? ttsLoadState.activeSessions ?? 0)
    ttsLoadState.maxSessions = Number(payload.maxSessions ?? ttsLoadState.maxSessions ?? 20)
    ttsLoadState.thresholdPercent = Number(payload.thresholdPercent ?? 90)
    ttsLoadState.queuePosition = Number(payload.queuePosition ?? ttsLoadState.queuePosition ?? 1)
    ttsLoadState.estimatedWaitSec = Number(payload.estimatedWaitSec ?? 12)
    if (payload.localPackSizeBytes) ttsLoadState.localPackSizeBytes = Number(payload.localPackSizeBytes)
  }
  pendingSpeechAfterModal = pendingText || currentSpeechText.value || ''
  ttsOverloadError.value = ''
  refreshLocalPackState()
  ttsOverloadModalVisible.value = true
}

const handleChooseWaitCloudTts = async () => {
  ttsQueueWaiting.value = true
  ttsOverloadError.value = ''
  const sid = sessionId || sessionData.value?.id
  try {
    const res = await acquireTtsLease(sid, 'wait')
    const d = res?.data || res || {}
    Object.assign(ttsLoadState, d)
    if (d.granted) {
      ttsQueueWaiting.value = false
      ttsOverloadModalVisible.value = false
      ttsConfig.engine = 'zhiwen_cloud'
      startTtsLeaseHeartbeat()
      ElMessage.success('已接入智问云端原声考场！')
      if (pendingSpeechAfterModal) speakQuestionText(pendingSpeechAfterModal)
      return
    }
  } catch (e) {}
  if (ttsWaitPollTimer) clearInterval(ttsWaitPollTimer)
  ttsWaitPollTimer = setInterval(async () => {
    try {
      const res = await acquireTtsLease(sid, 'wait')
      const d = res?.data || res || {}
      Object.assign(ttsLoadState, d)
      if (d.granted) {
        stopTtsLeaseTimers()
        ttsOverloadModalVisible.value = false
        ttsConfig.engine = 'zhiwen_cloud'
        startTtsLeaseHeartbeat()
        ElMessage.success('前面考场已释放名额，已自动切换云端原声！')
        if (pendingSpeechAfterModal) speakQuestionText(pendingSpeechAfterModal)
      }
    } catch (e) {}
  }, 4000)
}

const handleCancelWaitCloudTts = () => {
  stopTtsLeaseTimers()
  releaseTtsLease(sessionId || sessionData.value?.id).catch(() => {})
}

const handleStartLocalPackDownload = async () => {
  ttsOverloadError.value = ''
  if (localPackState.cached) {
    try {
      localPackState.downloading = true
      localPackState.downloadPercent = 90
      localPackState.statusText = '正在初始化本地 WebAssembly 语音引擎…'
      await ensureLocalWasmReady({
        manifestUrl: ttsLoadState.localPackManifestUrl,
        onStatus: (s) => { localPackState.statusText = s.message || '正在初始化…' }
      })
      localPackState.ready = true
      ttsConfig.engine = 'local_wasm'
      localStorage.setItem('interview_tts_config', JSON.stringify(ttsConfig))
      stopTtsLeaseTimers()
      releaseTtsLease(sessionId || sessionData.value?.id).catch(() => {})
      ttsOverloadModalVisible.value = false
      ElMessage.success('本地离线原声包已就绪，零等待零服务器压力！')
      if (pendingSpeechAfterModal) speakQuestionText(pendingSpeechAfterModal)
    } catch (err) {
      ttsOverloadError.value = err?.message || '初始化本地引擎失败，建议改用基础语音'
    } finally {
      localPackState.downloading = false
    }
    return
  }

  localDownloadAbortController = new AbortController()
  localPackState.downloading = true
  localPackState.downloadPercent = 0
  localPackState.statusText = '准备下载本地离线语音包…'
  try {
    await downloadLocalPack({
      manifestUrl: ttsLoadState.localPackManifestUrl,
      signal: localDownloadAbortController.signal,
      onProgress: (p) => {
        localPackState.downloadPercent = p.percent || 0
        localPackState.statusText = p.text || ''
      }
    })
    await refreshLocalPackState()
    localPackState.statusText = '正在初始化本地 WebAssembly 引擎…'
    await ensureLocalWasmReady({
      manifestUrl: ttsLoadState.localPackManifestUrl,
      onStatus: (s) => { localPackState.statusText = s.message || '正在初始化…' }
    })
    localPackState.ready = true
    ttsConfig.engine = 'local_wasm'
    localStorage.setItem('interview_tts_config', JSON.stringify(ttsConfig))
    stopTtsLeaseTimers()
    releaseTtsLease(sessionId || sessionData.value?.id).catch(() => {})
    ttsOverloadModalVisible.value = false
    ElMessage.success('本地语音包下载并启用成功！以后永久秒开不排队。')
    if (pendingSpeechAfterModal) speakQuestionText(pendingSpeechAfterModal)
  } catch (err) {
    if (err?.name !== 'AbortError') {
      ttsOverloadError.value = err?.message || '下载失败，请检查网络或改用基础语音'
    }
  } finally {
    localPackState.downloading = false
    localDownloadAbortController = null
  }
}

const handleCancelLocalPackDownload = () => {
  if (localDownloadAbortController) {
    try { localDownloadAbortController.abort() } catch (e) {}
    localDownloadAbortController = null
  }
  localPackState.downloading = false
  localPackState.statusText = ''
}

const handleClearLocalPack = async () => {
  await clearLocalPack()
  await refreshLocalPackState()
  if (ttsConfig.engine === 'local_wasm') {
    ttsConfig.engine = 'zhiwen_cloud'
    localStorage.setItem('interview_tts_config', JSON.stringify(ttsConfig))
  }
  ElMessage.success('已清理浏览器本地语音包缓存')
}

const handleChooseBasicVoice = () => {
  stopTtsLeaseTimers()
  handleCancelLocalPackDownload()
  releaseTtsLease(sessionId || sessionData.value?.id).catch(() => {})
  ttsConfig.engine = 'browser'
  localStorage.setItem('interview_tts_config', JSON.stringify(ttsConfig))
  ttsOverloadModalVisible.value = false
  ElMessage.info('已切换至浏览器基础自然语音')
  if (pendingSpeechAfterModal) speakBrowserSpeech(pendingSpeechAfterModal)
}

const handleTtsEngineChange = (engine) => {
  if (engine === 'local_wasm') {
    refreshLocalPackState()
  } else if (engine === 'zhiwen_cloud') {
    refreshTtsLoadStatus()
  } else {
    stopTtsLeaseTimers()
    releaseTtsLease(sessionId || sessionData.value?.id).catch(() => {})
  }
}
const testingTts = ref(false)
const ttsTestResult = ref(null)
let currentAudioElement = null
let currentAudioAbortController = null

const copyMeetingLink = () => {
  const roomUrl = typeof window !== 'undefined' ? window.location.href : ''
  if (navigator.clipboard && navigator.clipboard.writeText && roomUrl) {
    navigator.clipboard.writeText(roomUrl)
  }
  ElMessage.success('已复制当前考场链接')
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

const personaList = INTERVIEW_PERSONAS
const personaSessionKey = () => `interview_active_persona_${sessionId || sessionData.value?.id || 'current'}`
let hasManuallySwitchedPersona = false

const handleSwitchPersona = (style) => {
  hasManuallySwitchedPersona = true
  selectedPersonaStyle.value = style
  sessionData.value.interviewerStyle = style
  try {
    sessionStorage.setItem(personaSessionKey(), style)
  } catch (e) {}
  const meta = getPersonaByValue(style)
  if (taffyChatMessages.value.length <= 1) {
    taffyChatMessages.value = [{ role: 'taffy', content: meta.chatGreeting }]
  }
  ElMessage.success(`已切换主考官形象：${meta.displayTitle}`)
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
        personaStyle: selectedPersonaStyle.value || 'taffy',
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
  ElMessage.success('考官大脑与语音配置已保存生效')
}
const saveGeminiConfig = saveEngineConfig

const testFishAudioConnectivity = async () => {
  testingTts.value = true
  ttsTestResult.value = null
  const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
  const sampleText = isTaffy
    ? '你好呀！我是你的主考官永雏塔菲，请做好准备，我们即将进入技术深挖。'
    : `你好，我是今天的面试官${currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}，请做好准备，我们即将进入技术深挖。`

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
  return `主考官连线 · ${currentPersonaMeta.value.displayTitle}`
})

const currentPersonaMeta = computed(() => {
  const style = selectedPersonaStyle.value || sessionData.value?.interviewerStyle || 'taffy'
  return getPersonaByValue(style)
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
    // 仅在白板编码模式传递代码，面对面语音模式传候选人当前口述内容，避免默认 Java 模板污染自我介绍/八股启发
    const contextInput = answerMode.value === 'code'
      ? (liveCode.value || '').trim()
      : (currentAnswer.value || '').trim()
    const res = await getInterviewHint({
      sessionId: sessionId || sessionData.value?.id,
      turnId: currentTurn.value?.id,
      hintLevel: lvl,
      currentCode: contextInput
    })
    if (!res || (res.code !== undefined && res.code !== 200)) {
      throw new Error(res?.msg || '获取启发提示失败')
    }
    const payload = res.data || res
    currentHintText.value = payload.hint || payload.content || '考官建议：先明确核心结论，再结合自身项目案例与量化结果分点展开。'
    ElMessage.success(`已获取考官 Level ${lvl} 启发提示`)
    taffyMood.value = 'active'
    setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3500)
    speakQuestionText('苏格拉底启发提示：' + currentHintText.value)
  } catch (err) {
    console.warn('获取启发提示异常，降级显示内置启发:', err)
    ElMessage.warning(err.message || '启发提示暂未连通，已展示本地思路参考')
    if (currentStage.value === 1) {
      currentHintText.value = lvl === 1
        ? '【自我介绍结构启发】：建议按「核心技术栈 + 1~2 个代表项目（背景/职责/量化结果）+ 与目标岗位的匹配优势」控制在 2 分钟内讲清。'
        : lvl === 2
          ? '【亮点聚焦启发】：尽量避免罗列名词，重点讲清你在最复杂模块中的技术取舍、排查手段和可验证的线上指标提升。'
          : '【高阶表达启发】：结尾可自然抛出一个最拿手的架构难点，引导考官顺着你的优势区展开深挖。'
    } else if (lvl === 1) {
      currentHintText.value = '【思路选型启发】：先直接给出核心结论与底层机制，再结合典型业务场景说明为什么选它而不是替代方案。'
    } else if (lvl === 2) {
      currentHintText.value = '【边界防御提示】：补充高并发、空值/越界、故障降级或一致性边界条件下的防护与取舍思路。'
    } else {
      currentHintText.value = '【高阶调优启发】：从时间/空间复杂度、锁粒度、缓存一致性或线上可观测指标三个维度进一步深化。'
    }
  } finally {
    hintLoading.value = false
  }
}

const checkLocalCodeSyntax = (code, lang) => {
  const issues = []
  const stack = []
  const pairs = { ')': '(', '}': '{', ']': '[' }
  let inSingle = false
  let inDouble = false
  let escaped = false
  for (let i = 0; i < code.length; i++) {
    const ch = code[i]
    if (escaped) { escaped = false; continue }
    if (ch === '\\') { escaped = true; continue }
    if (!inDouble && ch === "'") { inSingle = !inSingle; continue }
    if (!inSingle && ch === '"') { inDouble = !inDouble; continue }
    if (inSingle || inDouble) continue
    if (ch === '(' || ch === '{' || ch === '[') stack.push(ch)
    else if (ch === ')' || ch === '}' || ch === ']') {
      if (stack.pop() !== pairs[ch]) {
        issues.push(`括号不匹配：多余或错位的 '${ch}'`)
        break
      }
    }
  }
  if (inSingle || inDouble) issues.push('存在未闭合的字符串引号')
  if (stack.length > 0) issues.push(`存在未闭合的括号：'${stack[stack.length - 1]}'`)
  if (lang === 'java' && !/\bclass\b/.test(code)) {
    issues.push('Java 代码中未检测到 class 声明')
  }
  if (lang === 'python' && !/\bdef\b|\bclass\b|print\s*\(/.test(code)) {
    issues.push('Python 代码中建议包含函数或主逻辑定义')
  }
  return issues
}

const testRunSandbox = async () => {
  if (!liveCode.value.trim()) {
    ElMessage.warning('代码内容不能为空')
    return
  }
  const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
  liveSandboxTesting.value = true
  liveSandboxResult.value = null
  try {
    const res = await runInterviewSandbox({
      language: liveCodeLang.value,
      sourceCode: liveCode.value
    })
    if (!res || (res.code !== undefined && res.code !== 200)) {
      throw new Error(res?.msg || '静态模拟接口返回异常')
    }
    const payload = res.data || res
    const st = payload?.status || res.status
    const stderrText = String(payload?.stderr || '')

    if (st === 'SECURITY_VIOLATION' && stderrText.includes('沙箱已禁用')) {
      // 生产环境为保障容器安全默认关闭服务端执行沙箱，自动降级为本地静态语法结构预检并诚实告知用户
      const syntaxIssues = checkLocalCodeSyntax(liveCode.value, liveCodeLang.value)
      if (syntaxIssues.length === 0) {
        liveSandboxResult.value = {
          status: 'SUCCESS',
          stdout: '【本地静态预检通过】括号配对、引号闭合与主结构完整。\n提示：生产容器执行沙箱处于安全只读模式，点击右侧「提交代码评测」可由 AI 考官完成完整复杂度与边界用例审计。',
          stderr: '',
          executionTimeMs: 4
        }
        ElMessage.info('本地静态预检通过（线上执行沙箱为安全只读模式，请点击「提交代码评测」获取完整 AI 审计）')
        taffyMood.value = 'cheer'
        setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 3000)
        speakQuestionText(isTaffy
          ? '代码结构静态预检通过啦！点右侧提交代码评测，让本考官帮你做深度复杂度和边界审查喵~'
          : '基础语法结构预检已通过，请点击提交代码评测，我将为你做完整的复杂度与边界审计。')
      } else {
        liveSandboxResult.value = {
          status: 'COMPILE_ERROR',
          stdout: '',
          stderr: '【本地静态预检发现问题】\n- ' + syntaxIssues.join('\n- '),
          executionTimeMs: 4
        }
        ElMessage.warning('静态预检发现语法结构问题，请修正后再提交')
        taffyMood.value = 'active'
        setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
        speakQuestionText(isTaffy
          ? '静态预检发现一点语法括号或结构问题，先修一下再提交哦喵~'
          : '基础语法结构预检发现问题，请排查括号或声明后再提交评测。')
      }
      return
    }

    liveSandboxResult.value = payload
    if (st === 'SUCCESS' || st === 'AC') {
      ElMessage.success('静态语法模拟检查通过')
      taffyMood.value = 'cheer'
      setTimeout(() => { if (taffyMood.value === 'cheer') taffyMood.value = 'idle' }, 3500)
      speakQuestionText(isTaffy
        ? '好耶！静态语法模拟检查通过，逻辑很清晰喵~！'
        : '静态语法模拟检查已通过，可以提交代码进入深度评测。')
    } else {
      ElMessage.warning(`代码试跑未通过（${st || 'CHECK_FAILED'}），请查看输出排查`)
      taffyMood.value = 'active'
      setTimeout(() => { if (taffyMood.value === 'active') taffyMood.value = 'idle' }, 3000)
      speakQuestionText(isTaffy
        ? '静态模拟发现一点问题，注意检查一下语法和边界哦喵~'
        : '静态模拟检查未通过，请重点排查语法与边界条件。')
    }
  } catch (err) {
    console.warn('静态模拟运行报错:', err)
    ElMessage.error(err.message || '静态模拟检查失败')
    liveSandboxResult.value = {
      status: 'RUNTIME_ERROR',
      stdout: '',
      stderr: '静态语法模拟检查异常: ' + (err.message || '系统限制'),
      executionTimeMs: 0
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
  const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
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
    if (!res || (res.code !== undefined && res.code !== 200)) {
      throw new Error(res?.msg || '代码提交评测失败')
    }
    const submission = res?.data || res || {}
    const passed = submission.passedTestCases ?? 0
    const total = submission.totalTestCases ?? 10
    const statusText = submission.executionStatus || 'accepted'
    ElMessage.success(`🚀 代码评测完成（${statusText} · 通过 ${passed}/${total} 用例）`)

    taffyChatMessages.value.push({
      role: 'taffy',
      content: isTaffy
        ? `代码审计完成喵~ 状态：${statusText}，通过 ${passed}/${total}，时间复杂度 ${submission.timeComplexity || 'O(n)'}，空间 ${submission.spaceComplexity || 'O(1)'}。`
        : `代码审计已完成。状态：${statusText}，通过 ${passed}/${total}，时间复杂度 ${submission.timeComplexity || 'O(n)'}，空间复杂度 ${submission.spaceComplexity || 'O(1)'}。`
    })

    currentAnswer.value = ''
    interimTranscript.value = ''
    answerMode.value = 'voice'

    await loadSession()
    if (sessionData.value?.status === 2) {
      if (isArchivingAudio.value) {
        ElMessage.info('正在自动保存本场面试录音…')
        await stopAndSaveSessionRecording({ quietIfEmpty: true })
      }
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

const stripMarkdownForSpeech = (raw) => {
  if (!raw) return ''
  return String(raw)
    .replace(/\*\*(.*?)\*\*/g, '$1')
    .replace(/__(.*?)__/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/^#{1,6}\s+/gm, '')
    .replace(/\s+/g, ' ')
    .trim()
}

const cleanQuestionText = computed(() => {
  const q = currentTurn.value?.question
  return q ? stripMarkdownForSpeech(q) : '考官正在准备开场问题，请稍候…'
})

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
const latestEvaluatedTurn = computed(() => {
  const list = answeredTurns.value
  return list.length > 0 ? list[list.length - 1] : null
})
const hasSpokenContent = computed(() => Boolean((currentAnswer.value || '').trim() || (interimTranscript.value || '').trim()))
const isCodingTurn = computed(() => {
  const dim = String(currentDimension.value || '')
  const q = String(currentTurn.value?.question || '')
  return /手撕|算法|编程|代码/.test(dim) || /请编写|手撕代码|实现一个函数|时间复杂度/.test(q)
})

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

const handleBack = async () => {
  if (isArchivingAudio.value) {
    ElMessage.info('正在自动保存本场面试录音…')
    await stopAndSaveSessionRecording({ quietIfEmpty: true })
  }
  router.push({ name: 'interviewIndex' })
}

// 动态全双工打断逻辑 (Barge-In)：仅由候选人主动点击「插话回答」触发，避免扬声器回声/环境噪音误触发掐断考官语音
const handleBargeInInterrupt = () => {
  if (!isInterviewerSpeaking.value) return
  console.log('[Barge-In] 候选人主动发声打断考官')
  stopAllTts()
  isBargeInActive.value = true
  ElMessage.info('已切换为您的发言，考官正在倾听')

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

      // 仅更新麦克风声波频谱与音量柱，严禁基于原始能量阈值自动打断考官 TTS
      // （外放回声、风扇噪音或麦克风 AGC 尖峰会误触发自杀式静音）
      consecutiveSpeechFrames = 0

      animFrameId = requestAnimationFrame(trackVolume)
    }
    trackVolume()
  } catch (e) {
    console.warn('候选人音频分析器初始化忽略:', e)
  }
}

// 初始化候选人音视频流与能量监听（支持视频/音频独立容错与考场内重连真实镜头）
let isRoomUnmounted = false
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

  if (!hasHardwareApi) {
    await attachVirtualVideo()
    isVirtualAudio.value = true
    micActive.value = true
    startVirtualAudioLoop()
    if (forceHardware) {
      ElMessage.warning('当前非 HTTPS 安全环境，浏览器禁止调用物理摄像头')
    }
    return
  }

  // 无摄像头演示模式：画面保持虚拟数字人，但仍静默尝试接入物理麦克风，确保默认自动开启全程永久录音
  if (isExplicitSimulation) {
    await attachVirtualVideo()
    try {
      const savedAudioId = sessionStorage.getItem(STORAGE_KEYS.AUDIO_DEVICE_ID) || ''
      const audioStream = await navigator.mediaDevices.getUserMedia({
        audio: savedAudioId
          ? { deviceId: { ideal: savedAudioId }, echoCancellation: true, noiseSuppression: true }
          : { echoCancellation: true, noiseSuppression: true }
      })
      if (isRoomUnmounted) {
        stopMediaStream(audioStream)
        return
      }
      const audioTrack = audioStream.getAudioTracks()[0]
      if (audioTrack && audioTrack.readyState === 'live') {
        candidateStream = audioStream
        isVirtualAudio.value = false
        micActive.value = true
        bindCandidateAudioAnalyser(audioTrack)
        if (!isCompleted.value && !userStoppedSessionRecording && !isArchivingAudio.value) {
          startSessionRecording({ auto: true })
        }
        return
      }
      stopMediaStream(audioStream)
    } catch (e) {
      console.warn('无摄像头演示模式下静默接入物理麦克风失败，降级虚拟音频:', e)
    }
    isVirtualAudio.value = true
    micActive.value = true
    startVirtualAudioLoop()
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

    // 若用户在授权/等待硬件期间已离开面试间，立即释放音视频轨，防止摄像头指示灯常亮泄漏
    if (isRoomUnmounted) {
      try {
        result.stream?.getTracks?.().forEach(t => t.stop())
        result.videoTrack?.stop?.()
        result.audioTrack?.stop?.()
      } catch (e) {}
      return
    }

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
      if (!isCompleted.value && !userStoppedSessionRecording && !isArchivingAudio.value) {
        startSessionRecording({ auto: true })
      }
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
    if (!micActive.value && isRecording.value) stopSpeechRecordingOnly(true)
    showNotice(micActive.value ? '麦克风已开启' : '麦克风已静音', 'info')
    return
  }
  const audioTracks = candidateStream.getAudioTracks()
  if (audioTracks.length > 0) {
    audioTracks[0].enabled = !audioTracks[0].enabled
    micActive.value = audioTracks[0].enabled
    if (sessionRecClonedTrack) {
      sessionRecClonedTrack.enabled = micActive.value
    }
    if (!micActive.value && isRecording.value) stopSpeechRecordingOnly(true)
    showNotice(micActive.value ? '麦克风已开启' : '麦克风已静音', 'info')
  } else {
    micActive.value = !micActive.value
    if (!micActive.value && isRecording.value) stopSpeechRecordingOnly(true)
    showNotice(micActive.value ? '麦克风已开启' : '麦克风已静音', 'info')
  }
}

// ==================== 语音合成 TTS 引擎 (按人设匹配男/女自然神经声线 + Fish Audio) ====================
const ttsVoiceLabel = ref('自然拟人语音 (载入中...)')
const isXiaoxiaoReady = ref(false)
let currentXiaoxiaoVoice = null
let maleMatureVoice = null
let maleYoungVoice = null
let femaleWarmVoice = null

const pickVoiceForCurrentPersona = () => {
  const profile = currentPersonaMeta.value.voiceProfile || 'female-warm'
  if (profile === 'male-mature') {
    return maleMatureVoice || maleYoungVoice || currentXiaoxiaoVoice
  }
  if (profile === 'male-young') {
    return maleYoungVoice || maleMatureVoice || currentXiaoxiaoVoice
  }
  return femaleWarmVoice || currentXiaoxiaoVoice
}

let speechDurationTimer = null
let ttsSpeakDelayTimer = null
let ttsSessionId = 0

const stopAllTts = () => {
  ttsSessionId++
  if (ttsSpeakDelayTimer) {
    clearTimeout(ttsSpeakDelayTimer)
    ttsSpeakDelayTimer = null
  }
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
  if ('speechSynthesis' in window && (window.speechSynthesis.speaking || window.speechSynthesis.pending)) {
    try {
      window.speechSynthesis.cancel()
    } catch (e) {}
  }
  currentUtterance = null
  if (speechDurationTimer) {
    clearTimeout(speechDurationTimer)
    speechDurationTimer = null
  }
  isInterviewerSpeaking.value = false
  clearAudioLipSync()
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

    const zhVoices = voices.filter(v => v.lang && (v.lang.includes('zh') || v.lang.includes('CN')))

    const xiaoxiao = zhVoices.find(v =>
      v.name.includes('Xiaoxiao') || v.name.includes('晓晓') || (v.voiceURI && v.voiceURI.includes('Xiaoxiao'))
    ) || zhVoices.find(v => v.name.includes('Xiaoyi') || v.name.includes('晓伊') || v.name.includes('Huihui'))

    const yunjianOrYunyang = zhVoices.find(v =>
      v.name.includes('Yunyang') || v.name.includes('云扬') || v.name.includes('Yunjian') || v.name.includes('云健')
    ) || zhVoices.find(v => v.name.includes('Kangkang') || v.name.includes('康康'))

    const yunxi = zhVoices.find(v =>
      v.name.includes('Yunxi') || v.name.includes('云希') || v.name.includes('Yunze')
    ) || yunjianOrYunyang

    femaleWarmVoice = xiaoxiao || zhVoices[0] || null
    maleMatureVoice = yunjianOrYunyang || yunxi || null
    maleYoungVoice = yunxi || yunjianOrYunyang || null
    currentXiaoxiaoVoice = femaleWarmVoice || maleYoungVoice || zhVoices[0] || null

    if (currentXiaoxiaoVoice) {
      isXiaoxiaoReady.value = true
      ttsVoiceLabel.value = maleMatureVoice && femaleWarmVoice
        ? '微软多角色自然声线（男/女自动匹配）'
        : `${currentXiaoxiaoVoice.name} (自然中文)`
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

const autoListenAfterInterviewer = () => {
  if (
    isCompleted.value ||
    submittingAnswer.value ||
    audioAutoplayBlocked.value ||
    answerMode.value !== 'voice' ||
    !micActive.value ||
    isRecording.value
  ) {
    return
  }
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SpeechRecognition) return
  setTimeout(() => {
    if (
      !isInterviewerSpeaking.value &&
      !audioAutoplayBlocked.value &&
      !isRecording.value &&
      !submittingAnswer.value &&
      !isCompleted.value &&
      micActive.value
    ) {
      startSpeechRecording({ silent: true })
    }
  }, 350)
}

const resolvePersonaVoiceNow = () => {
  if (!('speechSynthesis' in window)) return null
  const voices = window.speechSynthesis.getVoices() || []
  if (voices.length > 0 && !currentXiaoxiaoVoice) {
    const zhVoices = voices.filter(v => v.lang && (v.lang.includes('zh') || v.lang.includes('CN')))
    femaleWarmVoice = zhVoices.find(v =>
      v.name.includes('Xiaoxiao') || v.name.includes('晓晓') || (v.voiceURI && v.voiceURI.includes('Xiaoxiao'))
    ) || zhVoices.find(v => v.name.includes('Xiaoyi') || v.name.includes('晓伊') || v.name.includes('Huihui')) || zhVoices[0] || null
    maleMatureVoice = zhVoices.find(v =>
      v.name.includes('Yunyang') || v.name.includes('云扬') || v.name.includes('Yunjian') || v.name.includes('云健')
    ) || zhVoices.find(v => v.name.includes('Kangkang') || v.name.includes('康康')) || null
    maleYoungVoice = zhVoices.find(v =>
      v.name.includes('Yunxi') || v.name.includes('云希') || v.name.includes('Yunze')
    ) || maleMatureVoice || null
    currentXiaoxiaoVoice = femaleWarmVoice || maleYoungVoice || zhVoices[0] || null
    if (currentXiaoxiaoVoice) isXiaoxiaoReady.value = true
  }
  return pickVoiceForCurrentPersona()
}

const speakBrowserSpeech = (text) => {
  if (!text || !text.trim()) return
  const spoken = text.trim()
  currentSpeechText.value = spoken

  // 考官开口朗读时先暂停候选人收音，避免麦克风抢占状态
  if (isRecording.value) {
    stopSpeechRecordingOnly(true)
  }

  const synth = ('speechSynthesis' in window) ? window.speechSynthesis : null
  const needCancel = Boolean(synth && (synth.speaking || synth.pending))

  ttsSessionId++
  const mySessionId = ttsSessionId
  let hasNativeBoundary = false

  if (ttsSpeakDelayTimer) {
    clearTimeout(ttsSpeakDelayTimer)
    ttsSpeakDelayTimer = null
  }
  if (ttsHeartbeatInterval) {
    clearInterval(ttsHeartbeatInterval)
    ttsHeartbeatInterval = null
  }
  clearAudioLipSync()
  isInterviewerSpeaking.value = false
  stopTaffyLipSync()
  if (needCancel) {
    try {
      synth.cancel()
    } catch (e) {}
  }

  const triggerStageSyllablePulse = () => {
    if (digitalHumanRef.value && typeof digitalHumanRef.value.pulseSyllable === 'function') {
      digitalHumanRef.value.pulseSyllable()
    }
    if (taffy3DRef.value && typeof taffy3DRef.value.pulseSyllable === 'function') {
      taffy3DRef.value.pulseSyllable()
    }
  }

  const finishSpeakingSession = () => {
    if (mySessionId !== ttsSessionId) return
    isInterviewerSpeaking.value = false
    clearAudioLipSync()
    stopTaffyLipSync()
    if (speechDurationTimer) {
      clearTimeout(speechDurationTimer)
      speechDurationTimer = null
    }
    if (ttsHeartbeatInterval) {
      clearInterval(ttsHeartbeatInterval)
      ttsHeartbeatInterval = null
    }
    autoListenAfterInterviewer()
  }

  if (!synth) return

  const safetyMaxDuration = Math.min(45000, Math.max(6000, spoken.length * 320))
  if (speechDurationTimer) clearTimeout(speechDurationTimer)
  speechDurationTimer = setTimeout(() => {
    finishSpeakingSession()
  }, safetyMaxDuration)

  const doSpeak = () => {
    if (mySessionId !== ttsSessionId) return
    try {
      if (synth.paused) {
        try {
          synth.resume()
        } catch (e) {}
      }

      const utterance = new SpeechSynthesisUtterance(spoken)
      const personaVoice = resolvePersonaVoiceNow()
      if (personaVoice) {
        utterance.voice = personaVoice
      }
      utterance.lang = 'zh-CN'
      utterance.volume = 1.0
      utterance.rate = Number(currentPersonaMeta.value.voiceRate || 1.0)
      utterance.pitch = Number(currentPersonaMeta.value.voicePitch || 1.0)

      utterance.onboundary = () => {
        if (mySessionId !== ttsSessionId || !isInterviewerSpeaking.value) return
        hasNativeBoundary = true
        triggerStageSyllablePulse()
      }

      utterance.onstart = () => {
        if (mySessionId !== ttsSessionId) return
        isInterviewerSpeaking.value = true
        audioAutoplayBlocked.value = false
        startTaffyLipSync()
        triggerStageSyllablePulse()

        let heartbeatTick = 0
        if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
        // 仅在真正发声后按正常中文语速 (~3.4 音节/秒 -> 290ms) 驱动；若浏览器支持 onboundary 则交由真实词边界驱动
        ttsHeartbeatInterval = setInterval(() => {
          if (mySessionId !== ttsSessionId || !isInterviewerSpeaking.value) {
            clearInterval(ttsHeartbeatInterval)
            ttsHeartbeatInterval = null
            return
          }
          heartbeatTick++
          if (!hasNativeBoundary) {
            triggerStageSyllablePulse()
          }
          if (synth && heartbeatTick % 9 === 0 && synth.paused) {
            try { synth.resume() } catch (e) {}
          }
        }, 290)
      }

      utterance.onend = () => {
        // 声音结束立刻合嘴，杜绝无声空动
        finishSpeakingSession()
      }

      utterance.onerror = (e) => {
        if (mySessionId !== ttsSessionId) return
        if (e.error === 'interrupted' || e.error === 'canceled') return
        console.warn('TTS 发音状态反馈:', e.error)
        if (e.error === 'not-allowed') {
          audioAutoplayBlocked.value = true
        }
        // 未能正常发声时严格保持闭口，绝不无声张嘴
        finishSpeakingSession()
      }

      currentUtterance = utterance
      synth.speak(utterance)
    } catch (err) {
      console.warn('speechSynthesis 调用异常:', err)
      finishSpeakingSession()
    }
  }

  // Chromium / Edge 在 cancel() 同一个事件循环内立刻 speak() 会静默丢弃新语音，延迟 60ms 规避
  if (needCancel) {
    ttsSpeakDelayTimer = setTimeout(doSpeak, 60)
  } else {
    doSpeak()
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
      if (isRecording.value) stopSpeechRecordingOnly(true)
      isInterviewerSpeaking.value = true
      clearAudioLipSync()
      const detach = attachAudioLipSync(audio, {
        onFrame: ({ level, vowel, active }) => pushAudioLipSync(level, vowel, active)
      })
      if (detach) {
        detachActiveAudioLipSync = detach
        pushAudioLipSync(0, 'closed', true)
        stopTaffyLipSync()
      } else {
        startTaffyLipSync()
        if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
        ttsHeartbeatInterval = setInterval(() => {
          if (!isInterviewerSpeaking.value) {
            clearInterval(ttsHeartbeatInterval)
            ttsHeartbeatInterval = null
            return
          }
          if (digitalHumanRef.value && typeof digitalHumanRef.value.pulseSyllable === 'function') {
            digitalHumanRef.value.pulseSyllable()
          }
          if (taffy3DRef.value && typeof taffy3DRef.value.pulseSyllable === 'function') {
            taffy3DRef.value.pulseSyllable()
          }
        }, 280)
      }
    }

    audio.onended = () => {
      isInterviewerSpeaking.value = false
      clearAudioLipSync()
      stopTaffyLipSync()
      if (ttsHeartbeatInterval) {
        clearInterval(ttsHeartbeatInterval)
        ttsHeartbeatInterval = null
      }
      URL.revokeObjectURL(audioUrl)
      currentAudioElement = null
      autoListenAfterInterviewer()
    }

    audio.onerror = (e) => {
      console.warn('Fish Audio 播放异常:', e)
      isInterviewerSpeaking.value = false
      clearAudioLipSync()
      stopTaffyLipSync()
      if (ttsHeartbeatInterval) {
        clearInterval(ttsHeartbeatInterval)
        ttsHeartbeatInterval = null
      }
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

const playWavChunksSequentially = async ({ chunks, fetchBlobFn, mySessionId }) => {
  if (!chunks.length) return
  let nextPromise = fetchBlobFn(chunks[0])
  for (let i = 0; i < chunks.length; i++) {
    if (mySessionId !== ttsSessionId) return
    const curBlob = await nextPromise
    if (mySessionId !== ttsSessionId) return
    if (i + 1 < chunks.length) {
      nextPromise = fetchBlobFn(chunks[i + 1])
      nextPromise.catch(() => {})
    }
    const audioUrl = URL.createObjectURL(curBlob)
    try {
      await new Promise((resolve, reject) => {
        if (mySessionId !== ttsSessionId) {
          resolve()
          return
        }
        const audio = new Audio(audioUrl)
        currentAudioElement = audio
        audio.onplay = () => {
          if (mySessionId !== ttsSessionId) {
            try { audio.pause() } catch (e) {}
            resolve()
            return
          }
          if (isRecording.value) stopSpeechRecordingOnly(true)
          isInterviewerSpeaking.value = true
          audioAutoplayBlocked.value = false
          clearAudioLipSync()
          const detach = attachAudioLipSync(audio, {
            onFrame: ({ level, vowel, active }) => {
              if (mySessionId !== ttsSessionId) return
              pushAudioLipSync(level, vowel, active)
            }
          })
          if (detach) {
            detachActiveAudioLipSync = detach
            pushAudioLipSync(0, 'closed', true)
            stopTaffyLipSync()
            if (ttsHeartbeatInterval) {
              clearInterval(ttsHeartbeatInterval)
              ttsHeartbeatInterval = null
            }
          } else {
            startTaffyLipSync()
            if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
            ttsHeartbeatInterval = setInterval(() => {
              if (mySessionId !== ttsSessionId || !isInterviewerSpeaking.value) {
                clearInterval(ttsHeartbeatInterval)
                ttsHeartbeatInterval = null
                return
              }
              if (digitalHumanRef.value && typeof digitalHumanRef.value.pulseSyllable === 'function') {
                digitalHumanRef.value.pulseSyllable()
              }
              if (taffy3DRef.value && typeof taffy3DRef.value.pulseSyllable === 'function') {
                taffy3DRef.value.pulseSyllable()
              }
            }, 280)
          }
        }
        audio.onended = () => {
          // 本分句播放结束立即闭口，若下一句仍在合成缓冲则严禁空动嘴
          clearAudioLipSync()
          isInterviewerSpeaking.value = false
          stopTaffyLipSync()
          if (ttsHeartbeatInterval) {
            clearInterval(ttsHeartbeatInterval)
            ttsHeartbeatInterval = null
          }
          if (currentAudioElement === audio) currentAudioElement = null
          resolve()
        }
        audio.onpause = () => {
          if (mySessionId !== ttsSessionId) {
            clearAudioLipSync()
            isInterviewerSpeaking.value = false
            stopTaffyLipSync()
            if (currentAudioElement === audio) currentAudioElement = null
            resolve()
          }
        }
        audio.onerror = (ev) => {
          clearAudioLipSync()
          isInterviewerSpeaking.value = false
          stopTaffyLipSync()
          if (currentAudioElement === audio) currentAudioElement = null
          reject(new Error('音频解码播放失败'))
        }
        audio.play().catch((playErr) => {
          if (playErr?.name === 'NotAllowedError') {
            audioAutoplayBlocked.value = true
          }
          clearAudioLipSync()
          isInterviewerSpeaking.value = false
          stopTaffyLipSync()
          if (currentAudioElement === audio) currentAudioElement = null
          reject(playErr)
        })
      })
    } finally {
      URL.revokeObjectURL(audioUrl)
    }
  }
  if (mySessionId === ttsSessionId) {
    isInterviewerSpeaking.value = false
    clearAudioLipSync()
    stopTaffyLipSync()
    if (ttsHeartbeatInterval) {
      clearInterval(ttsHeartbeatInterval)
      ttsHeartbeatInterval = null
    }
    autoListenAfterInterviewer()
  }
}

const speakWithZhiwenCloud = async (text) => {
  stopAllTts()
  const persona = selectedPersonaStyle.value || 'taffy'
  if (personaToSid(persona) < 0) {
    speakBrowserSpeech(text)
    return
  }
  const mySessionId = ttsSessionId
  const sid = sessionId || sessionData.value?.id
  try {
    const leaseResp = await acquireTtsLease(sid, 'normal')
    const lease = leaseResp?.data || leaseResp || {}
    if (mySessionId !== ttsSessionId) return
    Object.assign(ttsLoadState, {
      available: lease.available !== undefined ? Boolean(lease.available) : ttsLoadState.available,
      activeSessions: Number(lease.activeSessions || 0),
      maxSessions: Number(lease.maxSessions || 12),
      loadPercent: Number(lease.loadPercent || 0),
      thresholdPercent: Number(lease.thresholdPercent || 90),
      overloaded: Boolean(lease.overloaded),
      hasLease: Boolean(lease.hasLease),
      queuePosition: Number(lease.queuePosition || 0),
      estimatedWaitSec: Number(lease.estimatedWaitSec || 12),
      localPackSizeBytes: Number(lease.localPackSizeBytes || ttsLoadState.localPackSizeBytes || 0),
      localPackManifestUrl: lease.localPackManifestUrl || '/tts-models/manifest.json'
    })
    if (lease.available === false) {
      speakBrowserSpeech(text)
      return
    }
    if (lease.granted === false || lease.overloaded) {
      openOverloadModal(lease, text)
      return
    }
    startTtsLeaseHeartbeat()
  } catch (e) {
    // 租约探针异常时静默尝试合成或回退
  }

  const chunks = splitTextIntoSpeechChunks(text, 48)
  if (!chunks.length) return
  currentAudioAbortController = new AbortController()
  const signal = currentAudioAbortController.signal
  // Sherpa-ONNX MeloTTS 默认语速略偏轻快，0.94x 对应自然舒缓的正常中文对话语速
  const speed = Number((Number(currentPersonaMeta.value?.voiceRate || 1.0) * 0.94).toFixed(2))
  try {
    await playWavChunksSequentially({
      chunks,
      mySessionId,
      fetchBlobFn: async (chunkText) => {
        const res = await fetchCloudTtsWav({ sessionId: sid, persona, text: chunkText, speed, signal })
        return res.blob
      }
    })
  } catch (err) {
    if (mySessionId !== ttsSessionId || err?.name === 'AbortError' || err?.name === 'NotAllowedError') return
    if (err?.overloaded || err?.status === 429) {
      openOverloadModal(err.payload || {}, text)
      return
    }
    console.warn('智问云端原声合成失败，自动回退基础语音:', err)
    isInterviewerSpeaking.value = false
    speakBrowserSpeech(text)
  }
}

const speakWithLocalWasm = async (text) => {
  stopAllTts()
  const persona = selectedPersonaStyle.value || 'taffy'
  const spkSid = personaToSid(persona)
  if (spkSid < 0) {
    speakBrowserSpeech(text)
    return
  }
  const mySessionId = ttsSessionId
  try {
    await refreshLocalPackState()
    if (!localPackState.cached) {
      openOverloadModal(ttsLoadState, text)
      return
    }
    await ensureLocalWasmReady({ manifestUrl: ttsLoadState.localPackManifestUrl })
    const chunks = splitTextIntoSpeechChunks(text, 38)
    const speed = Number((Number(currentPersonaMeta.value?.voiceRate || 1.0) * 0.94).toFixed(2))
    await playWavChunksSequentially({
      chunks,
      mySessionId,
      fetchBlobFn: async (chunkText) => {
        const out = await synthesizeLocalWasm(chunkText, spkSid, speed)
        return float32ToWavBlob(out.samples, out.sampleRate)
      }
    })
  } catch (err) {
    if (mySessionId !== ttsSessionId || err?.name === 'NotAllowedError') return
    console.warn('本地 WASM 语音合成失败，自动回退基础语音:', err)
    ElMessage.warning('本地语音包合成异常，已自动回退基础自然语音')
    speakBrowserSpeech(text)
  }
}

const speakQuestionText = (text) => {
  const spoken = stripMarkdownForSpeech(text)
  if (!spoken) return
  currentSpeechText.value = spoken
  if (ttsConfig.engine === 'zhiwen_cloud') {
    speakWithZhiwenCloud(spoken)
  } else if (ttsConfig.engine === 'local_wasm') {
    speakWithLocalWasm(spoken)
  } else if (ttsConfig.engine === 'fish_audio') {
    speakWithFishAudio(spoken)
  } else {
    speakBrowserSpeech(spoken)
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
  const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
  speakQuestionText(isTaffy
    ? '你好呀！我是你的主考官永雏塔菲，请做好准备，我们即将进入技术深挖。'
    : `你好，我是今天的面试官${currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}，请做好准备，我们即将进入技术深挖。`)
}

// ==================== 语音识别 ASR 引擎 ====================
let speechRestartTimestamps = []

const startSpeechRecording = (opts = {}) => {
  const silent = Boolean(opts && opts.silent)
  if (isInterviewerSpeaking.value) {
    stopAllTts()
  }

  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SpeechRecognition) {
    speechErrorHint.value = '当前浏览器不支持内置语音转写，推荐使用 Edge / Chrome 浏览器，或点击右上角“手动补充”继续对话。'
    if (!silent) {
      showNotice('当前浏览器暂不支持语音转写，建议使用 Edge 浏览器', 'warning')
    }
    return
  }

  speechErrorHint.value = ''
  clearAutoTurnTimers()

  if (!silent && !hasNotifiedMicOn.value) {
    showNotice('麦克风已就绪，请面对镜头自然开口回答', 'success')
    hasNotifiedMicOn.value = true
  }

  try {
    if (speechRecognitionInstance) {
      try {
        speechRecognitionInstance.onend = null
        speechRecognitionInstance.stop()
      } catch (e) {}
      speechRecognitionInstance = null
    }

    speechStartTime = Date.now()
    const recognition = new SpeechRecognition()
    recognition.lang = 'zh-CN'
    recognition.continuous = true
    recognition.interimResults = true

    recognition.onstart = () => {
      isRecording.value = true
      interimTranscript.value = ''
      if (!isArchivingAudio.value && !userStoppedSessionRecording && !isCompleted.value && !isVirtualAudio.value) {
        startSessionRecording({ auto: true })
      }
    }

    recognition.onresult = (event) => {
      speechErrorHint.value = ''
      let interim = ''
      let hasNewFinal = false
      for (let i = event.resultIndex; i < event.results.length; ++i) {
        if (event.results[i].isFinal) {
          const finalStr = event.results[i][0].transcript
          currentAnswer.value = (currentAnswer.value + ' ' + finalStr).trim()
          hasNewFinal = true
          const elapsedMin = (Date.now() - speechStartTime) / 60000
          if (elapsedMin > 0.05) {
            candidateWpm.value = Math.round(currentAnswer.value.length / elapsedMin)
          }
        } else {
          interim += event.results[i][0].transcript
        }
      }
      interimTranscript.value = interim
      if (interim) {
        clearAutoTurnTimers()
      } else if (hasNewFinal) {
        scheduleAutoTurnIfNeeded()
      }
    }

    recognition.onerror = (e) => {
      console.warn('语音识别事件:', e.error)
      if (e.error === 'not-allowed' || e.error === 'service-not-allowed') {
        speechErrorHint.value = '麦克风语音识别权限被拒绝，请在地址栏允许麦克风权限或点击“手动补充”。'
        isRecording.value = false
      } else if (e.error === 'network') {
        speechErrorHint.value = '浏览器在线语音转写服务连接受限，推荐使用 Microsoft Edge 浏览器或点击“手动补充”。'
        isRecording.value = false
      } else if (e.error === 'audio-capture') {
        speechErrorHint.value = '未检测到可用麦克风采集设备，请检查麦克风连接或点击“手动补充”。'
        isRecording.value = false
      } else if (e.error === 'aborted') {
        isRecording.value = false
      }
    }

    recognition.onend = () => {
      if (isRecording.value && speechRecognitionInstance === recognition) {
        const now = Date.now()
        speechRestartTimestamps = speechRestartTimestamps.filter(ts => now - ts < 3000)
        if (speechRestartTimestamps.length >= 3) {
          isRecording.value = false
          speechErrorHint.value = '语音识别多次意外中断，已自动暂停收音；请点击麦克风重试或使用“手动补充”。'
          return
        }
        speechRestartTimestamps.push(now)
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
    speechErrorHint.value = '启动语音识别失败，请检查麦克风权限或点击“手动补充”。'
    isRecording.value = false
  }
}

const stopSpeechRecordingOnly = (silent = false) => {
  clearAutoTurnTimers()
  isRecording.value = false
  hasNotifiedMicOn.value = false
  if (speechRecognitionInstance) {
    try {
      speechRecognitionInstance.onend = null
      speechRecognitionInstance.stop()
    } catch (e) {}
    speechRecognitionInstance = null
  }
  if (interimTranscript.value.trim()) {
    currentAnswer.value = (currentAnswer.value + ' ' + interimTranscript.value.trim()).trim()
    interimTranscript.value = ''
  }
  if (!silent) {
    showNotice('已暂停麦克风收音', 'info')
  }
}

const handleClearSpeechAnswer = () => {
  clearAutoTurnTimers()
  currentAnswer.value = ''
  interimTranscript.value = ''
  candidateWpm.value = 0
  showNotice('已清空本轮口述，请重新发言', 'info')
}

const handleSubmitAnswer = async () => {
  stopSpeechRecordingOnly(true)
  const text = currentAnswer.value.trim()
  if (!text) {
    ElMessage.warning('尚未识别到你的口述内容，请先面对镜头开口回答')
    return
  }

  submittingAnswer.value = true

  try {
    const res = await submitInterviewAnswer({
      sessionId: sessionId || sessionData.value?.id,
      turnId: currentTurn.value?.id,
      userAnswer: text
    })
    if (!res || (res.code !== undefined && res.code !== 200)) {
      throw new Error(res?.msg || '提交本轮回答失败，请重试')
    }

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

    currentAnswer.value = ''
    interimTranscript.value = ''
    candidateWpm.value = 0
    currentHintText.value = ''
    showLastEvalBanner.value = true

    await loadSession()

    if (sessionData.value?.status === 2) {
      if (isArchivingAudio.value) {
        ElMessage.info('正在自动保存本场面试录音…')
        await stopAndSaveSessionRecording({ quietIfEmpty: true })
      }
      ElMessage.success('全部面试交流已完成，正在为你打开终局诊断报告…')
      setTimeout(() => goToReport(), 1200)
      return
    }

    nextTick(() => {
      if (currentTurn.value?.question) {
        speakQuestionText(currentTurn.value.question)
      }
    })
  } catch (err) {
    ElMessage.error(err.message || '提交本轮回答失败，请重试')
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
    if (!res || (res.code !== undefined && res.code !== 200)) {
      throw new Error(res?.msg || '获取面试场次详情失败')
    }
    const data = res?.data || res || {}
    sessionData.value = data

    // 若用户在当前场次已手动切换主考官，刷新轮次数据时严禁覆盖回开场默认考官
    let persistedStyle = ''
    try {
      persistedStyle = sessionStorage.getItem(personaSessionKey()) || ''
    } catch (e) {}
    if (hasManuallySwitchedPersona) {
      sessionData.value.interviewerStyle = selectedPersonaStyle.value
    } else if (persistedStyle) {
      selectedPersonaStyle.value = persistedStyle
      sessionData.value.interviewerStyle = persistedStyle
    } else {
      selectedPersonaStyle.value = sessionData.value.interviewerStyle || 'taffy'
    }
    const loadedMeta = getPersonaByValue(selectedPersonaStyle.value)
    const isLoadedTaffy = selectedPersonaStyle.value === 'taffy'

    // 严密安全兜底：若该场次无考题或返回空数组，自动灌入第一轮破冰题目，防止考场白屏
    if (!sessionData.value.turns || sessionData.value.turns.length === 0) {
      sessionData.value.turns = [
        {
          id: 1,
          turnNum: 1,
          dimension: '自我介绍与职业背景',
          depthLevel: 1,
          stage: 1,
          question: isLoadedTaffy
            ? '你好呀！欢迎参加本次技术全真模拟面试，我是今天的主考官永雏塔菲喵~ 请先用2~3分钟做一个简要的自我介绍，可以重点介绍一下你的技术背景、最熟悉的技术栈以及主导过的核心业务项目！'
            : `你好，欢迎参加本次技术全真模拟面试，我是今天的主考官${loadedMeta.shortName || loadedMeta.name}。请先用2~3分钟做一个简要的自我介绍，重点说明你的技术背景、熟悉的技术栈以及主导过的核心项目。`
        }
      ]
    }
    if (!sessionData.value.totalTurns) {
      sessionData.value.totalTurns = 20
    }

    if (sessionData.value.durationSeconds) {
      timerSeconds.value = sessionData.value.durationSeconds
    }
    if (Array.isArray(sessionData.value.recordings)) {
      savedSessionRecordings.value = sessionData.value.recordings
    }

    if (taffyChatMessages.value.length <= 1) {
      taffyChatMessages.value = [{ role: 'taffy', content: loadedMeta.chatGreeting }]
    }

    if (sessionData.value.status === 2 || sessionData.value.status === 3) {
      if (timerInterval) clearInterval(timerInterval)
      if (isRecording.value) stopSpeechRecordingOnly()
      if (isInterviewerSpeaking.value && 'speechSynthesis' in window) window.speechSynthesis.cancel()
    }
  } catch (err) {
    console.warn('加载面试场次数据异常:', err)
    ElMessage.error(err?.msg || err?.message || '无法加载该面试场次，请确认登录状态或返回面试大厅重试')
    sessionData.value = null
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
      if (isArchivingAudio.value) {
        ElMessage.info('正在自动保存本场面试录音…')
        await stopAndSaveSessionRecording({ quietIfEmpty: true })
      }
      const res = await finishInterview(sessionId)
      if (!res || (res.code !== undefined && res.code !== 200)) {
        throw new Error(res?.msg || '交卷失败，请重试')
      }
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
    if (!isAudioLipSyncActive) {
      startTaffyLipSync()
    }
  } else {
    clearAudioLipSync()
    stopTaffyLipSync()
  }
})

watch(answerMode, (newMode) => {
  if (newMode === 'code' && isRecording.value) {
    stopSpeechRecordingOnly(true)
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
      const parsedTts = JSON.parse(savedTts)
      // 若旧版默认是 fish_audio 且用户未填入任何 Key，平滑升级为智问云端原声（东雪莲/永雏塔菲）
      if (parsedTts.engine === 'fish_audio' && !(parsedTts.fishApiKey && parsedTts.fishApiKey.trim())) {
        parsedTts.engine = 'zhiwen_cloud'
      }
      Object.assign(ttsConfig, parsedTts)
    } catch (e) {}
  }

  await loadSession()
  initXiaoxiaoVoice()
  refreshLocalPackState().catch(() => {})
  refreshTtsLoadStatus().catch(() => {})
  initCandidateMedia()
  startIdleBlinkLoop()
  window.addEventListener('beforeunload', handleBeforeUnload)

  timerInterval = setInterval(() => {
    if (!isCompleted.value) {
      timerSeconds.value++
    }
  }, 1000)

  nextTick(() => {
    // 首次进入考场：由 speakQuestionText 统一管理 TTS 播报、口型动效与时长兜底定时器（避免 4.5s 短定时器提前掐断开场提问）
    const isTaffy = (selectedPersonaStyle.value || 'taffy') === 'taffy'
    const fallbackWelcome = isTaffy
      ? '你好呀！欢迎参加本次技术全真模拟面试，我是今天的主考官永雏塔菲喵~ 请先用2~3分钟做一个简要自我介绍！'
      : `你好，欢迎参加本次技术全真模拟面试，我是今天的面试官${currentPersonaMeta.value.shortName || currentPersonaMeta.value.name}。请先做一个简要自我介绍。`
    const welcomeMsg = currentTurn.value?.question || fallbackWelcome
    try {
      speakQuestionText(welcomeMsg)
    } catch (e) {}
  })
})

onBeforeRouteLeave(async () => {
  if (isArchivingAudio.value) {
    ElMessage.info('正在自动保存本场面试录音…')
    await stopAndSaveSessionRecording({ quietIfEmpty: true })
  }
})

onBeforeUnmount(() => {
  isRoomUnmounted = true
  stopTtsLeaseTimers()
  handleCancelLocalPackDownload()
  releaseTtsLease(sessionId || sessionData.value?.id).catch(() => {})
  clearAutoTurnTimers()
  stopTaffyLipSync()
  window.removeEventListener('beforeunload', handleBeforeUnload)
  if (sessionMediaRecorder && sessionMediaRecorder.state !== 'inactive') {
    try { sessionMediaRecorder.stop() } catch (e) {}
  }
  sessionMediaRecorder = null
  cleanupSessionRecorderTracks()
  if (taffySpeechRec) {
    try {
      taffySpeechRec.onend = null
      taffySpeechRec.stop()
    } catch (e) {}
    taffySpeechRec = null
  }
  Object.values(drawerAudioUrls).forEach(url => {
    try { URL.revokeObjectURL(url) } catch (e) {}
  })
  if (idleBlinkTimer) clearInterval(idleBlinkTimer)
  if (timerInterval) clearInterval(timerInterval)
  if (ttsHeartbeatInterval) clearInterval(ttsHeartbeatInterval)
  if (bargeInResetTimeout) clearTimeout(bargeInResetTimeout)

  cleanupCandidateMedia()

  stopAllTts()

  if (speechRecognitionInstance) {
    try {
      speechRecognitionInstance.onend = null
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
  z-index: 1200;
  background: #F4F3EF;
  color: #1B2026;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", "Segoe UI", sans-serif;
}

.studio-room-root.fullscreen-mode {
  z-index: 1500;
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

/* 2. 1对1 面对面视频主舞台（主考官全画幅 + 候选人右下角画中画 PiP） */
.meeting-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  max-width: 1520px;
  width: 100%;
  margin: 0 auto;
  padding: 14px 20px 14px;
  display: flex;
  gap: 16px;
}

.video-stage-main {
  position: relative;
  flex: 1;
  min-width: 0;
  min-height: 0;
  border-radius: 18px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  background: radial-gradient(circle at 50% 34%, #FAF9F5 0%, #EFECE3 62%, #E3EDED 100%);
  border: 2px solid #DDD8CD;
  transition: border-color 0.22s ease, box-shadow 0.22s ease;
}

.video-stage-main.is-speaking {
  border-color: #1F5A62;
  box-shadow: 0 0 0 4px rgba(31, 90, 98, 0.12);
}

.video-stage-main.is-thinking {
  border-color: #B99254;
}

/* 开启手撕白板时：主舞台收纳至左侧，右侧展开代码白板，精简次要徽标防止挤压换行 */
.meeting-stage.coding-split .video-stage-main {
  flex: 0 0 380px;
}

.meeting-stage.coding-split .office-scene-pill,
.meeting-stage.coding-split .tile-reconnect-btn {
  display: none;
}

.meeting-stage.coding-split .tile-overlay-top {
  top: 12px;
  left: 12px;
  right: 12px;
}

.meeting-stage.coding-split .tile-persona-pill {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
}

.meeting-stage.coding-split .pip-ident {
  white-space: nowrap;
}

/* 视窗顶栏浮层 */
.tile-overlay-top {
  position: absolute;
  top: 16px;
  left: 18px;
  right: 18px;
  z-index: 8;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  pointer-events: none;
}

.tile-overlay-top > * {
  pointer-events: auto;
}

.tile-top-left-group {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.tile-persona-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 12px 4px 5px;
  border-radius: 999px;
  border: 1px solid #D9D3C7;
  background: rgba(252, 252, 250, 0.94);
  backdrop-filter: blur(10px);
  color: #1B2026;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: 0 4px 14px rgba(27, 32, 38, 0.08);
}

.tile-persona-pill.photoreal {
  background: rgba(20, 25, 31, 0.72);
  border-color: rgba(255, 255, 255, 0.22);
  color: #F6F7F9;
}

.tile-persona-pill.photoreal .caret {
  color: rgba(255, 255, 255, 0.72);
}

.tile-persona-pill:hover {
  border-color: #1F5A62;
}

.pill-mini-avatar {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  object-fit: cover;
  object-position: center 20%;
  border: 1.5px solid rgba(255, 255, 255, 0.75);
  flex-shrink: 0;
}

.office-scene-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  border-radius: 999px;
  background: rgba(20, 25, 31, 0.62);
  border: 1px solid rgba(255, 255, 255, 0.18);
  backdrop-filter: blur(10px);
  color: #EAECEF;
  font-size: 11px;
  font-weight: 500;
}

.office-scene-pill.light-studio {
  background: rgba(252, 252, 250, 0.9);
  border-color: rgba(36, 91, 99, 0.18);
  color: #245B63;
}

.hd-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #4ADE80;
}

.dropdown-persona-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 0;
}

.dropdown-mini-avatar {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  object-fit: cover;
  object-position: center 20%;
  flex-shrink: 0;
}

.dropdown-persona-info {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.dp-name {
  font-size: 13px;
  font-weight: 600;
  color: #1B2026;
}

.dp-role {
  font-size: 11px;
  color: #707882;
}

.tile-state-pill.photoreal {
  background: rgba(20, 25, 31, 0.72);
  border-color: rgba(255, 255, 255, 0.22);
  color: #F4F6F8;
}

.tile-state-pill.photoreal.speaking {
  background: rgba(31, 90, 98, 0.88);
  border-color: rgba(155, 211, 216, 0.55);
  color: #FFFFFF;
}

.tile-state-pill.photoreal.speaking .eq-bars span {
  background: #9EE8C5;
}

.tile-state-pill.photoreal.listening {
  background: rgba(33, 108, 76, 0.88);
  border-color: rgba(143, 229, 188, 0.5);
  color: #FFFFFF;
}

.caret {
  color: #7C848E;
  font-size: 11px;
}

.tile-state-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 13px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.92);
  border: 1px solid #DDD8CD;
  color: #464E57;
  font-size: 12px;
  font-weight: 600;
  backdrop-filter: blur(8px);
}

.tile-state-pill.speaking {
  background: rgba(227, 239, 239, 0.96);
  border-color: #B4D1D3;
  color: #1F5A62;
}

.tile-state-pill.listening {
  background: rgba(229, 242, 236, 0.96);
  border-color: #B9D9C8;
  color: #2E7D5B;
}

.tile-state-pill.interrupted {
  background: #FAF2E6;
  border-color: #E5CFA8;
  color: #A86B22;
}

/* 主考官全画幅舞台 */
.interviewer-canvas {
  flex: 1;
  min-height: 0;
  position: relative;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  padding-top: 56px;
  padding-bottom: 196px;
  cursor: pointer;
}

.interviewer-canvas.is-photoreal {
  padding: 0;
  background: #14191E;
}

.interviewer-canvas.is-taffy-3d {
  padding: 0;
  cursor: default;
}

.meeting-stage.coding-split .interviewer-canvas {
  padding-top: 48px;
  padding-bottom: 248px;
}

.meeting-stage.coding-split .interviewer-canvas.is-photoreal,
.meeting-stage.coding-split .interviewer-canvas.is-taffy-3d {
  padding: 0;
}

/* 4 位 100% 原创自研 2.5D 半写实数字人实时渲染舞台 */
.human-live-stage {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: #14191E;
}

.human-voice-halo {
  position: absolute;
  inset: 0;
  pointer-events: none;
  box-shadow: inset 0 0 0 3px rgba(74, 222, 128, 0.38), inset 0 0 42px rgba(31, 90, 98, 0.25);
  z-index: 3;
}

.taffy-live-stage {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.taffy-model-wrapper {
  height: 100%;
  max-height: 540px;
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
  top: 66px;
  left: 50%;
  transform: translateX(-50%);
  padding: 7px 15px;
  border-radius: 999px;
  background: #1F5A62;
  color: #FFFFFF;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  z-index: 9;
}

.persona-emblem-stage {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
}

.emblem-circle {
  width: 112px;
  height: 112px;
  border-radius: 30px;
  background: #FCFCFA;
  border: 2px solid #1F5A62;
  color: #1F5A62;
  font-size: 34px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 12px 30px rgba(31, 90, 98, 0.08);
}

.emblem-circle.pulsing {
  box-shadow: 0 0 0 12px rgba(31, 90, 98, 0.14);
}

.emblem-name {
  font-size: 20px;
  font-weight: 700;
  color: #1B2026;
}

.emblem-sub {
  font-size: 13px;
  color: #646C75;
}

.eq-bars {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  height: 11px;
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
  50% { height: 11px; }
}

/* 左下角：面对面双人实时对话字幕卡（预留右侧 316px 给候选人画中画小窗，绝不遮挡） */
.dialogue-caption-dock {
  position: absolute;
  left: 20px;
  right: 320px;
  bottom: 20px;
  z-index: 8;
  border-radius: 15px;
  background: rgba(252, 252, 250, 0.94);
  border: 1px solid #DDD8CD;
  box-shadow: 0 10px 28px rgba(27, 32, 38, 0.08);
  backdrop-filter: blur(12px);
  overflow: hidden;
}

.meeting-stage.coding-split .dialogue-caption-dock {
  left: 12px;
  right: 12px;
  bottom: 120px;
}

.caption-interviewer-part {
  padding: 12px 16px 10px;
}

.caption-candidate-part {
  padding: 9px 16px 11px;
  background: #F6F4EE;
  border-top: 1px solid #E5E0D5;
  transition: background-color 0.2s ease;
}

.caption-candidate-part.listening {
  background: #EFF7F3;
  border-top-color: #C7E0D2;
}

.caption-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 5px;
}

.caption-meta-row.compact {
  margin-bottom: 4px;
}

.caption-speaker-tag {
  font-size: 11px;
  font-weight: 600;
  color: #1F5A62;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.caption-self-label {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 11px;
  font-weight: 600;
  color: #5C656E;
}

.caption-self-label.active {
  color: #216C4C;
}

.rec-live-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #2E7D5B;
  flex-shrink: 0;
  animation: pulseDot 1.3s ease-in-out infinite;
}

@keyframes pulseDot {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.45; transform: scale(0.82); }
}

.caption-inline-tools {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.caption-mini-btn {
  padding: 2px 9px;
  border-radius: 6px;
  border: 1px solid #D8D2C5;
  background: #FCFCFA;
  color: #464E57;
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
}

.caption-mini-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.caption-mini-btn.warn {
  border-color: #E2C08A;
  background: #FAF2E6;
  color: #8E5912;
}

.interviewer-question-line {
  font-size: 15px;
  font-weight: 600;
  line-height: 1.56;
  color: #1B2026;
  max-height: 112px;
  overflow-y: auto;
}

.meeting-stage.coding-split .interviewer-question-line {
  font-size: 12.5px;
  line-height: 1.48;
  max-height: 60px;
}

.candidate-caption-line {
  font-size: 13.5px;
  line-height: 1.5;
  color: #1B2026;
  max-height: 54px;
  overflow-y: auto;
}

.meeting-stage.coding-split .candidate-caption-line {
  font-size: 12px;
  max-height: 36px;
}

.interim-inline {
  color: #216C4C;
  font-weight: 500;
}

.caption-placeholder {
  color: #707882;
  font-size: 12.5px;
}

.caption-placeholder.warn {
  color: #9C6214;
}

/* 右下角悬浮小窗（PiP）：候选人实时摄像头 */
.candidate-pip-card {
  position: absolute;
  right: 20px;
  bottom: 20px;
  width: 280px;
  height: 184px;
  z-index: 10;
  border-radius: 15px;
  overflow: hidden;
  background: #14191E;
  border: 2.5px solid rgba(252, 252, 250, 0.92);
  box-shadow: 0 14px 36px rgba(27, 32, 38, 0.24);
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.candidate-pip-card.is-listening {
  border-color: #2E7D5B;
}

.candidate-pip-card.is-talking {
  border-color: #36A174;
  box-shadow: 0 14px 36px rgba(27, 32, 38, 0.24), 0 0 0 4px rgba(54, 161, 116, 0.25);
}

.meeting-stage.coding-split .candidate-pip-card {
  right: 12px;
  bottom: 12px;
  width: 156px;
  height: 98px;
  border-radius: 11px;
}

.pip-top-bar {
  position: absolute;
  top: 8px;
  left: 8px;
  right: 8px;
  z-index: 4;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.pip-ident {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 8px;
  border-radius: 999px;
  background: rgba(16, 20, 25, 0.72);
  backdrop-filter: blur(6px);
  color: #F4F6F8;
  font-size: 11px;
  font-weight: 600;
}

.cam-source-tag {
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  background: rgba(46, 125, 91, 0.92);
  color: #FFFFFF;
}

.cam-source-tag.virtual {
  background: rgba(168, 107, 34, 0.92);
  color: #FFFFFF;
}

.tile-reconnect-btn {
  padding: 1px 6px;
  border-radius: 999px;
  border: 1px solid rgba(155, 211, 216, 0.6);
  background: rgba(31, 90, 98, 0.92);
  color: #FFFFFF;
  font-size: 10px;
  font-weight: 600;
  cursor: pointer;
}

.pip-vu-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 4px 8px;
  border-radius: 999px;
  background: rgba(16, 20, 25, 0.72);
  backdrop-filter: blur(6px);
  color: #E2E7EC;
  font-size: 10px;
  font-weight: 600;
}

.pip-vu-pill.muted {
  background: rgba(180, 65, 60, 0.88);
  color: #FFFFFF;
}

.mini-vu-bars {
  display: flex;
  align-items: flex-end;
  gap: 2px;
  height: 13px;
}

.mini-vu-bar {
  width: 2.5px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.35);
  transition: height 0.08s ease;
}

.mini-vu-bar.active {
  background: #5FD39E;
}

.candidate-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  background: #14191E;
}

.candidate-video-elem {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.candidate-video-elem.is-mirror {
  transform: scaleX(-1);
}

.candidate-video-elem.stream-hidden {
  opacity: 0;
}

.camera-off-stage {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  background: #181E24;
  color: #D2D8DF;
}

.camera-off-avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: #27313A;
  border: 1px solid #3C4956;
  color: #E8ECEF;
  font-size: 16px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.camera-reopen-btn {
  padding: 4px 11px;
  border-radius: 999px;
  border: 1px solid #48646A;
  background: rgba(31, 90, 98, 0.35);
  color: #CFE9EA;
  font-size: 11px;
  font-weight: 600;
  cursor: pointer;
}

/* 可选右侧手撕代码白板 */
.coding-whiteboard-panel {
  flex: 1;
  min-width: 0;
  min-height: 0;
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 18px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.whiteboard-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.whiteboard-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}

.whiteboard-badge {
  font-size: 12px;
  font-weight: 700;
  padding: 3px 10px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
}

.whiteboard-sub {
  font-size: 12px;
  color: #646C75;
}

.whiteboard-head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.lang-pills {
  display: flex;
  gap: 5px;
}

.lang-pill {
  padding: 4px 10px;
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

.wb-ghost-btn {
  padding: 5px 10px;
  border-radius: 7px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #555E68;
  font-size: 12px;
  cursor: pointer;
}

.wb-ghost-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.whiteboard-problem-bar {
  font-size: 13px;
  line-height: 1.55;
  color: #2A323B;
  background: #F6F4EE;
  border: 1px solid #E5E0D5;
  border-radius: 10px;
  padding: 10px 13px;
  max-height: 92px;
  overflow-y: auto;
}

.studio-code-textarea {
  flex: 1;
  min-height: 0;
  width: 100%;
  resize: none;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid #2A323B;
  background: #192126;
  color: #E2E8F0;
  font-family: ui-monospace, SFMono-Regular, "JetBrains Mono", Menlo, Consolas, monospace;
  font-size: 13px;
  line-height: 1.6;
  outline: none;
}

.sandbox-result-box {
  border-radius: 10px;
  background: #141B1F;
  border: 1px solid #2A323B;
  padding: 10px 14px;
  max-height: 118px;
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

.whiteboard-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
}

.code-run-btn {
  background: #E3EFEF;
  border-color: #BBD4D6;
  color: #1F5A62;
  font-weight: 600;
}

.submit-primary-btn {
  background: #1F5A62;
  border-color: #1F5A62;
  font-weight: 600;
}

/* 轻量浮动提示条（顶部居中，不遮挡考官面部、字幕卡与右下角小窗） */
.floating-banner {
  position: absolute;
  left: 50%;
  top: 64px;
  transform: translateX(-50%);
  z-index: 12;
  max-width: min(760px, calc(100% - 40px));
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 9px 15px;
  border-radius: 12px;
  box-shadow: 0 10px 28px rgba(27, 32, 38, 0.14);
}

.floating-banner.hint {
  background: #FAF2E6;
  border: 1px solid #E5CFA8;
  color: #7D4F18;
}

.floating-banner.eval {
  background: #FCFCFA;
  border: 1px solid #C8DDD2;
  color: #1B2026;
}

.floating-banner-body {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.floating-tag {
  font-size: 11px;
  font-weight: 700;
  padding: 2px 9px;
  border-radius: 999px;
  background: #F1DFC0;
  color: #8A5516;
  white-space: nowrap;
}

.floating-tag.eval {
  background: #E5F2EC;
  color: #2E7D5B;
}

.floating-text {
  font-size: 13px;
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.floating-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.floating-link {
  border: none;
  background: transparent;
  color: #1F5A62;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.floating-close {
  border: none;
  background: transparent;
  color: #7C848E;
  font-size: 18px;
  line-height: 1;
  cursor: pointer;
}

/* 3. 底部视频会议控制坞 */
.meeting-dock {
  height: 70px;
  background: #FCFCFA;
  border-top: 1px solid #DDD8CD;
  padding: 0 22px;
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}

.dock-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.dock-left {
  justify-content: flex-start;
}

.dock-center {
  justify-content: center;
  gap: 10px;
}

.dock-right {
  justify-content: flex-end;
}

.dock-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 38px;
  padding: 0 13px;
  border-radius: 10px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  color: #2B333C;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.16s ease, background-color 0.16s ease, color 0.16s ease;
}

.dock-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.dock-btn.active {
  background: #E3EFEF;
  border-color: #B4D1D3;
  color: #1F5A62;
  font-weight: 600;
}

.dock-btn.danger {
  background: #FBECEB;
  border-color: #E5B9B7;
  color: #B4413C;
  font-weight: 600;
}

.dock-btn.suggest-code {
  border-color: #1F5A62;
}

.auto-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #B8B2A5;
}

.auto-dot.on {
  background: #2E7D5B;
}

.suggest-dot,
.unread-dot-inline {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #B4413C;
}

.suggest-dot {
  background: #1F5A62;
}

.count-pill {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
  font-weight: 700;
}

/* 中央面对面核心发言按钮 */
.dock-primary-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 44px;
  padding: 0 24px;
  border-radius: 999px;
  border: 1px solid #1F5A62;
  background: #1F5A62;
  color: #FFFFFF;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 0.18s ease, transform 0.15s ease;
}

.dock-primary-btn:hover:not(:disabled) {
  background: #17464D;
}

.dock-primary-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.dock-primary-btn.listening {
  background: #E5F2EC;
  border-color: #2E7D5B;
  color: #1E6144;
}

.dock-primary-btn.listening:hover:not(:disabled) {
  background: #D7EBE1;
}

.dock-primary-btn.barge {
  background: #FAF2E6;
  border-color: #C78E3B;
  color: #8E5912;
}

.dock-primary-btn.barge:hover:not(:disabled) {
  background: #F4E4CB;
}

.dock-secondary-btn {
  height: 44px;
  padding: 0 16px;
  border-radius: 999px;
  border: 1px solid #D5CFC2;
  background: #F6F4EE;
  color: #464E57;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.dock-secondary-btn.recording {
  background: #FBECEB;
  border-color: #E2A8A5;
  color: #B4413C;
}

.pulse-ring {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #C78E3B;
  animation: pulseDot 1.2s ease-in-out infinite;
}

.dock-hangup-btn {
  height: 38px;
  padding: 0 16px;
  border-radius: 10px;
  border: 1px solid #D99F9C;
  background: #B4413C;
  color: #FFFFFF;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.dock-hangup-btn:hover {
  background: #993430;
}

.studio-fade-enter-active,
.studio-fade-leave-active {
  transition: opacity 0.2s ease;
}

.studio-fade-enter-from,
.studio-fade-leave-to {
  opacity: 0;
}

@media (max-width: 1120px) {
  .meeting-dock {
    grid-template-columns: auto 1fr auto;
    padding: 0 12px;
  }
  .dock-btn {
    padding: 0 9px;
    font-size: 12px;
  }
}

@media (max-width: 900px) {
  .dialogue-caption-dock {
    right: 16px;
    left: 16px;
    bottom: 14px;
  }
  .candidate-pip-card {
    width: 150px;
    height: 102px;
    right: 14px;
    bottom: auto;
    top: 58px;
  }
  .stage-rail {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .eq-bars.active span,
  .rec-live-dot,
  .pulse-ring {
    animation: none;
  }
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

/* 永久录音控制与考情抽屉卡片 */
.dock-btn.rec-archive-btn.recording {
  background: #FBECEB;
  border-color: #D96B66;
  color: #B4413C;
}

.archive-rec-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #A0A6AD;
  flex-shrink: 0;
}

.archive-rec-dot.on {
  background: #C93A34;
  animation: recBlink 1.1s ease-in-out infinite;
}

@keyframes recBlink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.35; }
}

.drawer-rec-card {
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
  border-radius: 12px;
  padding: 12px 14px;
  margin-bottom: 14px;
}

.drawer-rec-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.drawer-rec-title {
  font-size: 13px;
  font-weight: 700;
  color: #1B2026;
}

.drawer-rec-toggle {
  padding: 4px 11px;
  border-radius: 7px;
  border: 1px solid #1F5A62;
  background: #1F5A62;
  color: #FFFFFF;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.drawer-rec-toggle.recording {
  border-color: #B4413C;
  background: #B4413C;
}

.drawer-rec-empty {
  font-size: 12px;
  color: #646C75;
  line-height: 1.55;
}

.drawer-rec-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.drawer-rec-item {
  background: #FCFCFA;
  border: 1px solid #E2DDD2;
  border-radius: 9px;
  padding: 9px 11px;
}

.drawer-rec-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.drawer-rec-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.dr-name {
  font-size: 12px;
  font-weight: 600;
  color: #1B2026;
}

.dr-sub {
  font-size: 11px;
  color: #646C75;
}

.drawer-rec-actions {
  display: flex;
  gap: 6px;
}

.dr-btn {
  padding: 3px 8px;
  border-radius: 6px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #1B2026;
  font-size: 11px;
  cursor: pointer;
}

.dr-btn.primary {
  border-color: #1F5A62;
  background: #1F5A62;
  color: #FFFFFF;
}

.dr-btn.danger:hover {
  border-color: #B4413C;
  color: #B4413C;
  background: #FBECEB;
}

.drawer-rec-audio {
  width: 100%;
  height: 32px;
  margin-top: 8px;
}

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
