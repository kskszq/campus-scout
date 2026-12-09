Vue.component("footBar", {
  template: `
    <div class="foot">
      <div class="foot-box" :class="{active: activeBtn === 1}" @click="toPage(1)">
        <div class="foot-view"><i class="el-icon-s-home"></i></div>
        <div class="foot-text">首页</div>
      </div>
      <div class="foot-box" :class="{active: activeBtn === 2}" @click="toPage(2)">
        <div class="foot-view"><i class="el-icon-discover"></i></div>
        <div class="foot-text">附近</div>
      </div>
      <div class="foot-box" @click="toPage(0)" title="发布探店笔记">
        <div class="add-btn-wrap"><i class="el-icon-plus"></i></div>
      </div>
      <div class="foot-box" :class="{active: activeBtn === 3}" @click="toPage(3)">
        <div class="foot-view"><i class="el-icon-service"></i></div>
        <div class="foot-text">客服</div>
      </div>
      <div class="foot-box" :class="{active: activeBtn === 4}" @click="toPage(4)">
        <div class="foot-view"><i class="el-icon-user"></i></div>
        <div class="foot-text">我的</div>
      </div>
    </div>
  `,
  props: ['activeBtn'],
  methods: {
    toPage(i) {
      if (i === 0) {
        location.href = "/blog-edit.html";
      } else if (i === 4) {
        location.href = "/info.html";
      } else if (i === 3) {
        location.href = "/assistant.html";
      } else if (i === 2) {
        location.href = "/shop-list.html?type=1&name=%E9%99%84%E8%BF%91%E5%A5%BD%E5%BA%97";
      } else if (i === 1) {
        location.href = "/";
      }
    }
  }
});
