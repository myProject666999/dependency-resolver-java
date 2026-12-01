# dependency-resolver-java

一个用 Java 21 实现的单模块 Maven 依赖解析器：输入是**根的直接依赖声明**和一个
**仓库接口**，输出是**确定性的解析结果**与**可校验的锁文件**。仓库在测试中全部使用
内存假实现（`InMemoryRepository` / `RecordingRepository`），不访问网络。

- 语言/运行时：JDK 21（`maven.compiler.release=21`）
- 构建：Maven 3.9+
- 测试：JUnit 5（Jupiter 5.11.4），共 112 个测试，全部离线可跑

```bash
mvn test          # 编译并运行全部测试（首次会从 Maven Central 拉取 JUnit）
mvn -o test       # 依赖已缓存时完全离线运行
mvn clean package
```

> 本仓库不包含任何真实网络访问代码；`src/main` 里唯一的 `Repository` 实现是线程安全的
> 内存实现 `com.example.depres.repo.InMemoryRepository`，供测试与嵌入使用。

---

## 1. 快速上手

```java
// 1) 构造内存仓库并发布描述（测试仓库的描述字节约定见下文第 5 节）
InMemoryRepository repo = new InMemoryRepository();
repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "1.0"));
repo.publishStandard("g", "B", "1.0", Dependency.of("g", "C", "2.0"));
repo.publishStandard("g", "C", "1.0");
repo.publishStandard("g", "C", "2.0");

// 2) 根的直接依赖，按声明顺序给出
List<Dependency> roots = List.of(
        Dependency.of("g", "A", "1.0"),
        Dependency.of("g", "B", "1.0"));

// 3) 解析（Resolver 无状态、线程安全，可被多线程共享）
Resolver resolver = new Resolver();                 // 硬区间冲突默认报错
ResolveResult result = resolver.resolve(roots, repo);

System.out.print(result.toCanonicalString());
// g:A:1.0 depth=1 path=root -> g:A:1.0
// g:B:1.0 depth=1 path=root -> g:B:1.0
// g:C:1.0 depth=2 path=root -> g:A:1.0 -> g:C:1.0

// 4) 写锁（临时文件 + 重命名，原子替换）
Path lock = Path.of("depres-lock.txt");
resolver.writeLock(lock, result);

// 5) 带锁解析：锁中版本固定，校验摘要与全部硬区间
ResolveResult locked = resolver.resolveLocked(roots, repo, lock);
```

冲突策略可切换为告警：

```java
Resolver warnResolver = new Resolver(ResolveOptions.of(ConflictPolicy.WARN));
ResolveResult warned = warnResolver.resolve(rootsWithConflict, repo);
warned.warnings();   // 结构化的 ResolutionWarning（含选定版本、被违反区间、两条路径）
```

### 主要 API

| 类型 | 职责 |
| --- | --- |
| `com.example.depres.resolve.Resolver` | 公开入口：`resolve(...)`、`resolveLocked(...)`、`writeLock(...)`、`lockFor(...)` |
| `ResolveResult` / `ResolvedNode` | 按坐标字节序排列的结果；节点带选定版本、深度、获胜请求路径、描述字节 |
| `ResolveOptions` / `ConflictPolicy` | `FAIL`（默认）/ `WARN` |
| `com.example.depres.repo.Repository` | 仓库接口，恰好两个方法：`listVersions(Coordinate)`、`readDescriptor(Coordinate, String)` |
| `repo.InMemoryRepository` | 线程安全内存仓库；`publishStandard(...)` 按题目约定生成描述字节 |
| `model.Coordinate` / `Version` / `VersionRange` / `Requirement` / `Dependency` / `Exclusion` / `Descriptor` | 领域模型与版本/区间规则 |
| `lock.LockFile` / `lock.LockIO` | 锁文件的构造、解析校验、原子写入 |
| `error.*` | `InvalidVersion`、`InvalidRange`、`VersionConflict`、`LockStale`、`ChecksumMismatch`、`UnsupportedLockVersion`、`CorruptLock`、`RepositoryAccessException`、`AmbiguousVersion`、`NoVersionInRange` |

---

## 2. 版本语法与比较

### 2.1 语法

版本字符串 = 点分数字核心段，可选一个 `-限定词[数字]` 后缀：

```
\d+(\.\d+)* (-(alpha|beta|rc|sp)\d*)?
```

- 限定词只接受小写 `alpha`、`beta`、`rc`、`sp`；后缀数字缺省为 `0`（`1.0-rc` 等价于
  `1.0-rc0`）。
- 其他一切写法（`1.0-foo`、`v1.0`、`1..0`、`1.0-RC1`、`1.0-rc1.2`、`1.0+build` …）
  一律抛 `InvalidVersion`。
- 数字段用 `BigInteger` 解析，不存在溢出问题。

### 2.2 比较规则（`Version.compareTo`）

1. 数字段**补零对齐**后逐段按数值比较。因此 `1.0` 与 `1.0.0` 比较相等
   （`equals`/`hashCode` 也按规范化身份）；`1.9 < 1.10`。
2. 核心相同才比较限定词，顺序（从低到高）为：

   ```
   alpha(0) < beta(1) < rc(2) < 无限定词(3) < sp(4)
   ```

3. 同限定词比较后缀数字（缺省 0）。

题目给出的两个锚点由测试固定：

```
1.0-rc1  < 1.0        // rc 排名低于“无限定词”
1.0      < 1.0-sp1    // “无限定词”低于 sp
```

注意**核心段优先于限定词**：`1.0-sp99 < 1.1`（核心 `1.0 < 1.1`）。这与“先补零对齐
数字段、再排限定词”的文字规则一致。

**歧义版本**：仓库同一坐标同时返回 `1.0` 与 `1.0.0` 这类比较相等但字符串不同的版本时，
解析在加载版本列表阶段抛 `AmbiguousVersion`，不做任意取舍（精确重复的字符串视为同一条
目录项）。

### 2.3 区间

硬要求写成数学区间，边界符号 `[` `]` 为闭、`(` `)` 为开：

- 双侧：`[1.0,2.0)`、`[1.0,2.0]`、`(1.0,1.5]`、`(1.0,2.0)`；
- 单值精确：`[1.5]` 等价于 `[1.5,1.5]`；
- 开放端：`(,1.5]`、`[1.0,)`（空白在边界两侧被容忍）。

包含判断严格按端点规则，且用第 2.2 节的版本序。关键断言：

```
[1.0,2.0) 包含 2.0-rc1
```

因为 `2.0-rc1` 与上界核心相同（`2.0`），而 `rc < 无限定词`，所以它低于 `2.0`，落在
开上界之内；`2.0` 正式版与 `2.0-sp1` 不在区间内。区间场景中仓库有
`1.0、1.5、2.0-rc1、2.0、2.1`，区间内最高者正是 `2.0-rc1`（测试
`AcceptanceScenariosTest#scenario5...` 固定）。

以下写法抛 `InvalidRange`，且异常携带**声明所在的请求路径**：缺少右括号
（`[1.0,2.0`）、下界高于上界（`[2.0,1.0]`）、相等边界配开区间形成空区间
（`(1.0,1.0)`、`[1.0,1.0)`）、逗号过多、无逗号却用圆括号 `(1.5)`、边界版本本身非法
等。根直接声明里的坏区间路径为 `root -> g:C:[...]`；描述里的坏区间路径形如
`root -> g:A:1.0 -> g:C:[1.0,2.0`。

---

## 3. 解析算法：广度优先 + 最近者胜出

### 3.1 遍历与调解

1. 根的直接依赖按**声明顺序**入队，深度为 **1**；每个请求携带坐标、原始要求文本、
   解析后的要求、完整 `RequestPath`、深度，以及沿路径累积的排除集合。
2. FIFO 广度优先展开。出队一个请求时：
   - 若该坐标已有胜出请求 → 本次请求**落选**：不做版本选择、**不读取其描述**、
     其子树整个丢弃（环由此自然终止：第二次遇到已胜出坐标即落选）。
   - 否则该请求**胜出**：
     - 软要求（裸版本，如 `1.0`）：直接选定该版本；
     - 硬区间：调用 `Repository.listVersions`，检测 `AmbiguousVersion`，取区间内
       比较最高的版本；区间无匹配抛 `NoVersionInRange`；
     - 带锁时优先使用锁中固定版本（见第 6 节）。
   - 读取胜出版本的描述（带锁时校验摘要），仅展开**胜出节点**描述中的依赖。
3. 同一坐标多次出现的胜负完全由 BFS 出队顺序决定：深度最小者胜；深度相同则 BFS 顺序
   （等价于从根出发的声明/遍历先后）靠前的请求胜。

这正是题目四个验收场景所固定的行为：

| 场景 | 关键输入 | 结果 |
| --- | --- | --- |
| 1 | 根 `A:1.0, B:1.0`；`A→C:1.0`，`B→C:2.0`，两处 C 深度 2 | 先声明的 A 路径胜：`C:1.0` |
| 2 | 根对 `A` 的声明带排除 `g:C` | A 子树无 C；`B→C:2.0` 成为 `C:2.0` |
| 3 | `A→B→C:3.0`（C 深度 3）与 `D→C:1.0`（C 深度 2） | 更浅的 D 路径胜：`C:1.0`，`C:3.0` 落选 |
| 4 | `A→F:1.0`；`E→X:1.0→F:2.0→G:1.0`；F 深度 2 经 A 胜出 | `F:1.0`、无 G；描述读取恰为 `A:1.0,E:1.0,F:1.0,X:1.0`，`F:2.0`/`G` 零读取 |
| 5 | C 五版本，根要求 `[1.0,2.0)` | 选定 `2.0-rc1`；仓库倒序返回结果不变 |
| 6 | 根先 `A:[1.0]` 再 `B:1.0`；`B→A:[2.0]` | A 深度 1 胜出为 `1.0`；遍历后检查抛 `VersionConflict` |

场景 4 的读取集合由 `RecordingRepository` 逐调用记录并断言，保证“落选路径子树不取描述”
不是口头承诺。

### 3.2 排除声明的路径作用域

排除项写成 `组:名称`，`名称` 可为 `*`，`*:*` 表示排除一切；匹配按 UTF-8 字符串精确
匹配组/名称（通配段匹配任意值）。

排除**沿它所在的边向下累积**，只影响该请求路径下的子树：

- 根→`A` 声明上的排除 `g:C` 进入 `A` 的路径排除集；展开 `A` 的描述时过滤其直接依赖
  `C`，并继续对 `A` 的所有后代生效。
- `A` 的描述里对 `C` 的声明自带的排除，只进入 `C` 请求的累积集，影响 `C` 的子树，
  不过滤 `C` 自身。
- 不同路径的排除集互不共享；落选请求的子树根本不展开，其排除声明也无任何效果。

### 3.3 成环与终止

每个坐标的第一个出队请求成为胜者并写入 `winners`；之后任何对该坐标的请求（无论来自
环上哪条边）出队时立即落选，不再展开。因此依赖环不会导致无限遍历。
`AcceptanceScenariosTest#cycleTerminates...` 用 `A→B→A` 固定该行为。

### 3.4 展开后的硬区间检查（冲突）

遍历结束后，对**所有从保留子树中创建的请求**按 BFS 遭遇顺序检查（既包括胜出请求，
也包括像 `B→A:[2.0]` 这样自身调解落选、但其声明仍是保留图中一条边的请求）：

- 硬区间不包含该坐标最终选定版本 → 冲突；软要求永不触发。
- `FAIL` 策略（默认）：抛 `VersionConflict`，信息包含
  - 选定版本；
  - 被违反的区间原文；
  - **两条请求各自的路径**：决定选定版本的胜出请求路径，与违反区间的请求路径。

  场景 6 的异常字段被精确断言为：

  ```
  coordinate      = g:A
  selected        = 1.0
  violatedRange   = [2.0]
  winningPath     = root -> g:A:[1.0]
  violatingPath   = root -> g:B:1.0 -> g:A:[2.0]
  ```

- `WARN` 策略：不抛异常，把同样的信息收集为 `ResolveResult.warnings()` 中的
  `ResolutionWarning`，解析结果照常返回。

落选请求**子树内部**的请求不可能出现在检查集合里——那些描述从未被读取、请求从未被
创建——这就是“落选子树里的请求不参与检查”的实现方式。

---

## 4. 确定性、排序与并发

- 结果节点按坐标键 `group:name` 的 **UTF-8 无符号字节序**排序（`util.ByteOrder`），
  锁行使用同一比较器。
- `ResolveResult.toCanonicalString()` 每个坐标一行：

  ```
  group:name:selectedVersion depth=<d> path=<RequestPath.render()>
  ```

  末尾带换行；`toString()` 即该字符串。相同输入两次解析逐字相同；与
  `Repository.listVersions` 返回顺序无关（选择最大值用版本比较器，歧义对显式报错；
  测试分别用插入序、倒序、固定种子乱序三种仓库验证）。
- `Resolver` 只有一个不可变的 `ResolveOptions` 字段，每次调用新建 `ResolutionEngine`
  与全部遍历状态；`InMemoryRepository` 用 `ConcurrentHashMap` + 同步版本表。16 线程 ×
  50 次共享同一 `Resolver` 的并发测试断言所有线程的规范字符串与基线完全一致
  （`DeterminismAndConcurrencyTest`），WARN 冲突输入另有 8 线程稳定性测试。

---

## 5. 锁文件格式

文本格式，UTF-8，行尾 `\n`：

```
# depres-lock v1
g:A:1.0 sha256=a946ece92940357bc285ab460d3957bf4dd0c5429432d1ea36c7ec0f4f4b437c
g:B:1.0 sha256=f94f1770ff3c353af57a883b38768046b9feb4dfddf346d8b49f7eba0e4d84a3
g:C:1.0 sha256=713c7ec64e15e0caa48587ee972ca277d274ce8d48d2d1266c73f13f39e06312
# digest 438aea4edaed676a28649ff742ca19e9037c70c3f883e115c0ca5e2e62d35aa1
```

规则：

1. 第一行固定 `# depres-lock v1`。
2. 每个解析出的坐标一行：`组:名称:版本` + 一个空格 + `sha256=` + 该版本**描述原始字节**
   的小写十六进制 SHA-256；各行按坐标字节序排列。
3. 最后一行 `# digest ` + 64 位小写十六进制摘要；摘要输入是**此前全部内容**
   （首行与每个坐标行，**每行含换行符**）的 SHA-256；digest 行自身不计入。
4. 测试仓库约定：坐标 `g:X:V` 的描述字节是字符串 `descriptor of g:X:V` 的 UTF-8。
   上面三个行哈希与末行 digest 已由 `GoldenLockTest` 逐字节断言——生成的锁文件与题目
   给出的黄金文本**完全相同**（包括结尾换行）。

### 5.1 读取校验与错误分类（`LockIO.read`）

按固定顺序校验，错误类型与题目一一对应：

| 条件 | 异常 |
| --- | --- |
| 首行不是 `# depres-lock vN` | `CorruptLock` |
| 头版本 `N > 1` | `UnsupportedLockVersion`（携带 found/supported） |
| 头版本低于 1 | `CorruptLock` |
| 缺少末行 / 末行不是 `# digest <64hex>` / digest 行后有多余内容 | `CorruptLock` |
| 按文件精确前缀重算的 digest 与末行不符 | `CorruptLock`（信息含记录值与重算值） |
| 锁行不符合 `组:名称:版本 sha256=<hex>`、版本非法、坐标重复 | `CorruptLock` |
| 锁定版本的描述字节摘要与锁记录不同 | `ChecksumMismatch`（含坐标、版本、期望/实际哈希；**不回退重解析**） |
| 解析图有锁中没有的坐标，或锁中有图中不再出现的坐标 | `LockStale`（两类坐标列表都带出） |
| 锁固定版本不满足某条保留请求的硬区间 | `LockStale`（带出坐标、锁定版本、区间、两条路径） |

### 5.2 带锁解析语义

- 锁中固定版本**优先于区间选择**：胜出请求即使是硬区间，也直接用锁行版本，不再调用
  `listVersions` 选最高；但所有硬区间仍参与第 3.4 节检查，不满足一律 `LockStale`
  （带锁时不受 `ConflictPolicy.WARN` 影响——锁的完整性契约优先）。
- 每个被展开的胜出节点读取描述后立即校验字节摘要；不符抛 `ChecksumMismatch`。
- 遍历结束做坐标集合相等性检查与硬区间检查；任何 `LockStale` 都不产生结果/锁。
- **锁新鲜时**，带锁解析与不带锁解析的 `ResolveResult`（含规范字符串）必须相同：
  因为新鲜锁里的版本正是无锁解析选定的版本，描述子树相同，调解结构相同。
  `GoldenLockTest#lockedResolutionWithFreshLockEqualsUnlockedCanonicalString` 固定该性质；
  另有测试证明锁钉住区间内的 `1.5` 时优先于区间选出的 `2.0-rc1`，而钉住区间外的 `2.0`
  （`[1.0,2.0)` 不含正式版 2.0）报 `LockStale`。

### 5.3 原子写入

`LockIO.writeAtomic`：在目标文件**同一目录**创建 `.depres-lock-*.tmp` 临时文件，写入全部
字节，`fs` 级替换时优先 `ATOMIC_MOVE + REPLACE_EXISTING`，不支持时回退普通
`REPLACE_EXISTING` 移动；任何失败都删除临时文件并抛 `LockWriteException`。由于改名是
最后一步，写入失败时旧锁文件保持原样（`LockFileBehaviorTest#failedAtomicWrite...` 用
只读目录制造临时文件创建失败，断言旧内容不变且无临时文件残留）。

解析与写锁是两个显式步骤：`resolver.resolve(...)` 成功后才调用 `writeLock`；仓库读取
抛异常时解析整体失败，调用方不会进入写锁，因而不会写出半个锁文件
（`ErrorPathAndRedactionTest` 断言目标路径不存在；若已有旧锁则内容不变）。

---

## 6. 凭据脱敏

仓库地址可能形如 `https://user:password@host/path`。解析器自身从不把仓库地址放进
结果或错误消息；当仓库实现抛出的上游异常消息里带有这种 URL 时，
`RepositoryAccessException` 会先用 `util.SecretRedactor.redact` 把整个 user-info
替换为 `***`（`https://user:password@h` → `https://***@h`；无 scheme 的
`user:pass@host` 同样处理），再嵌入消息。测试断言错误信息含根到坐标路径、不含密码与
完整 `user:password`，且保留主机。`SecretRedactor` 是公开工具，日志侧若需要记录异常
文本也应经过它。

---

## 7. 两个设计取舍的论证（题目要求）

### 7.1 硬区间冲突：默认报错（FAIL），允许切换告警（WARN）

**默认 `FAIL` 的理由。** 本解析器的产物是要进入构建与锁文件的依赖图，而一条硬区间是
声明方的**数学契约**（例如 `[2.0]` 要求恰好 2.0）。调解采用“最近者胜出”后，最终版本
由深度/声明顺序决定，可能让一条较深路径上的硬区间落空（验收场景 6：根直接要
`A:[1.0]` 并胜出为 1.0，而 `B→A:[2.0]` 是保留图中的请求）。此时：

- 若静默接受，锁文件会把一个**与某条声明矛盾**的图固化下来；后续任何人 `--locked`
  构建都会得到一个名义上满足全部声明、实际上违反硬约束的结果，问题被锁和缓存放大；
- 硬区间通常用于表达“必须在这个范围/精确版本内”的兼容或安全边界，违反它比“构建失败”
  风险高得多——可能是 API 不兼容或已知漏洞区间之外的版本；
- 失败信息已经给出选定版本、被违反区间和两条路径，调用方可以用调整声明顺序、加排除、
  放宽/修正区间或升级直接依赖来解决，修复路径明确；
- 可复现性要求解析器对同一输入给出确定结论；告警通道把“是否接受矛盾”的决定权显式交给
  调用者，而不是让库悄悄选择。

**何时用 WARN。** 迁移期（大量历史声明本身互相矛盾、但旧构建一直靠某种宽容行为运行）、
只需要图用于分析/可视化、或 CI 中希望先收集全部冲突再统一处理时，可用
`ResolveOptions.of(ConflictPolicy.WARN)`；结构化警告随结果返回，便于聚合与告警。
带锁路径不受 WARN 影响：锁代表一次已确认的解析，锁版本违反硬区间或坐标集合漂移都必须
`LockStale`，否则锁的可校验性失去意义。

**代价对比。** FAIL 的代价是部分“过去能构建”的输入现在直接失败，需要人工介入；
WARN 的代价是矛盾图可能流入产物、警告可能被忽略，且调用方必须自己决定语义。本实现
让严格性成为默认、宽容成为显式选项。

### 7.2 “最近者胜出” vs “取最高版本”

两种调解在**同一组请求**上可能给出不同版本。最直接的分歧输入就是验收场景 1：

```
根依次声明 A:1.0、B:1.0
A:1.0 依赖 C:1.0
B:1.0 依赖 C:2.0
```

- **最近者胜出（本实现，Maven 风格 nearest-wins）**：两处 C 深度都是 2，深度相同取
  BFS 中靠前的路径，即 `A→C` 先 encountered → 选定 **`C:1.0`**；`B→C:2.0` 落选，
  `C:2.0` 描述不读取。
- **取最高版本（highest-version，类似“总是选最新”的策略）**：在所有请求要求/可用版本
  中取最高 → 选定 **`C:2.0`**，与路径深度和声明顺序无关。

更极端的分歧是深度优先于高低：根直接声明 `C:1.0`（深度 1），同时
`D:1.0→C:2.0`（深度 2）。最近者胜出选 `1.0`（更浅），取最高选 `2.0`。区间场景也有
差异形态：`[1.0,2.0)` 在两者下都会选区间最高 `2.0-rc1`（因为区间选择本身就是
highest-in-range），但当一个浅层软要求 `1.0` 与深层硬区间 `[2.0,3.0)` 冲突时，
nearest-wins 选浅层 `1.0` 并在检查阶段报 `VersionConflict`，而 highest 策略会选 `2.x`
并可能直接满足区间。

**各自的代价。**

- *最近者胜出*
  - 优点：结果由树的位置和声明顺序决定，**可解释、可复现**，与 Maven 等主流构建工具
    的心智模型一致；天然支持**剪枝**——落选请求的子树整体丢弃，仓库调用更少（场景 4
    中 `F:2.0` 及其子树 `G` 的描述零读取，读取集合恰为 4 个描述）；不需要先遍历完
    整棵图就能定胜负。
  - 代价：可能选到较旧版本，把升级责任留给声明方；同深度平局依赖声明顺序，因此
    **根依赖顺序是语义的一部分**（文档与规范已固定为“先声明者胜”，并由测试锁定）；
    浅层旧要求与深层新约束的矛盾要靠展开后的硬区间检查暴露（即第 3.4 节），调用方需
    处理 `VersionConflict`。
- *取最高版本*
  - 优点：倾向于更新的版本，通常更早获得修复与新特性；不依赖声明顺序（在“所有请求
    候选集合”确定后），平局问题更少；对“希望全局最新”的生态更直观。
  - 代价：必须先收集**所有路径上的全部请求**才能比较，无法在调解点剪枝落选子树——
    即使某个深层请求注定不影响深度优先的选择，其所在子树的描述往往仍需展开（或至少
    要遍历全部声明），仓库读取与延迟更大；选中的新版本可能破坏浅层声明隐含的兼容
    预期（软要求 `1.0` 只是偏好，但 highest 会用 `2.0` 覆盖它）；多路径硬区间互相
    矛盾时，“取最高”并不能让所有区间同时满足，仍需冲突处理；结果对仓库发布了哪些
    新版本更敏感（新增一个更高版本就会改变构建），可复现性更依赖锁。

本实现选择最近者胜出，是因为题目明确规定了 BFS 深度/顺序规则与落选子树丢弃语义，
且该策略让“仓库不应收到落选节点描述读取”这一可观测保证成立；锁文件则在其上提供
跨时间的可复现性。

---

## 8. 测试清单（离线，112 个）

| 测试类 | 覆盖内容 |
| --- | --- |
| `model/VersionTest` | 语法接受/拒绝、限定词顺序、补零对齐、相等规范化与 hashCode、全序排序、路径附着 |
| `model/VersionRangeTest` | 四种端点组合、`[1.5]`、开放端、`[1.0,2.0)` 含 `2.0-rc1`、全部非法区间、最高匹配 |
| `model/CoordinateExclusionTest` | 坐标解析、UTF-8 字节序、通配排除匹配、非法 token |
| `resolve/AcceptanceScenariosTest` | 题目场景 1–6、环终止、根重复坐标、WARN 策略、精确描述读取集合 |
| `lock/GoldenLockTest` | 三个行哈希与末行 digest 的**黄金向量逐字节一致**、黄金文本解析、新鲜锁等价 |
| `lock/LockFileBehaviorTest` | v2 头、缺/错 digest、篡改、坏行、多余尾行、两类 LockStale、硬区间 LockStale、ChecksumMismatch、锁钉优先/越界、只读目录原子写失败保旧 |
| `resolve/DeterminismAndConcurrencyTest` | 重复解析逐字相同、三种版本列表顺序一致、16 线程共享 Resolver、WARN 并发 |
| `resolve/ErrorPathAndRedactionTest` | 嵌套/根 InvalidRange 路径、读取/列表异常包装与路径、凭据脱敏、失败不写锁、旧锁保留 |
| `util/SecretRedactorTest` | URL/裸凭据脱敏、主机保留、普通文本与 null 不受影响 |
| `support/RecordingRepository` | 测试用读取调用记录装饰器（测试基础设施） |

测试不访问网络；`InMemoryRepository` 的描述字节默认遵循题目约定
`descriptor of g:X:V`，因此黄金哈希可直接在测试中复算。

---

## 9. 范围与非目标

- 仓库接口是题目定义的两个方法；本工程不实现真实 HTTP/Maven 元数据客户端，也不解析
  真实 `pom.xml`——描述（依赖声明 + 原始字节）由 `Repository` 实现提供，测试用内存假
  实现。
- 版本模型只支持题目规定的点分数字 + `alpha/beta/rc/sp` 限定词语法；不支持 SemVer
  的点分预发布（`1.0.0-rc.1`）、构建元数据（`+build`）等写法，这些按要求报
  `InvalidVersion`。
- 不做依赖下载、制品校验之外的构建动作；锁文件是本格式 `# depres-lock v1`，不是
  Maven 原生 `maven-dependency-plugin` 的锁。
