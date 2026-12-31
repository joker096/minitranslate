"""Reference implementation of fastText lid.176.ftz (format v12) for verification.
Used only at development time to validate the Kotlin port.
"""
import struct, math, sys

MAGIC = 793712314

def std_log(x):
    # fastText utils: std_log(x) = log(x + 1e-5)
    return math.log(x + 1e-5)

class Reader:
    def __init__(self, data): self.d = data; self.o = 0
    def u8(self): v = self.d[self.o]; self.o += 1; return v
    def i32(self): v = struct.unpack_from('<i', self.d, self.o)[0]; self.o += 4; return v
    def i64(self): v = struct.unpack_from('<q', self.d, self.o)[0]; self.o += 8; return v
    def cstr(self):
        end = self.d.index(b'\x00', self.o)
        s = self.d[self.o:end].decode('utf-8', 'surrogateescape'); self.o = end + 1; return s

class Matrix:
    def __init__(self, r):
        self.qnorm = bool(r.u8())
        self.m = r.i64(); self.n = r.i64()
        self.codesize = r.i32()
        self.codes = r.d[r.o:r.o+self.codesize]; r.o += self.codesize
        self.pq_dim = r.i32(); self.nsubq = r.i32(); self.dsub = r.i32(); self.lastdsub = r.i32()
        self.cent = struct.unpack_from('<' + 'f'*(self.pq_dim*256), r.d, r.o)
        r.o += self.pq_dim*256*4
        self.norm_codes = None
        if self.qnorm:
            self.norm_codes = r.d[r.o:r.o+self.m]; r.o += self.m
            npq_dim = r.i32(); self.npq_nsubq = r.i32(); self.npq_dsub = r.i32(); self.npq_lastdsub = r.i32()
            self.npq_cent = struct.unpack_from('<' + 'f'*(npq_dim*256), r.d, r.o)
            r.o += npq_dim*256*4
    def centroid(self, m, code):
        if m == self.nsubq - 1:
            off = (m * 256 * self.dsub) + code * self.lastdsub
            d = self.lastdsub
        else:
            off = (m * 256 + code) * self.dsub
            d = self.dsub
        return self.cent[off:off + d]
    def dot_row(self, vec, i):
        norm = 1.0
        if self.qnorm: norm = self.npq_cent[self.norm_codes[i]]
        dot = 0.0
        base = i * self.nsubq
        for m in range(self.nsubq):
            c = self.centroid(m, self.codes[base+m])
            v = vec[m*self.dsub:]
            for j, cv in enumerate(c): dot += cv * v[j]
        return dot * norm
    def add_row(self, vec, i):
        norm = 1.0
        if self.qnorm: norm = self.npq_cent[self.norm_codes[i]]
        base = i * self.nsubq
        for m in range(self.nsubq):
            c = self.centroid(m, self.codes[base+m])
            off = m*self.dsub
            for j, cv in enumerate(c): vec[off+j] += cv * norm

class DenseMatrix:
    def __init__(self, r):
        self.m = r.i64(); self.n = r.i64()
        self.data = struct.unpack_from('<' + 'f'*(self.m*self.n), r.d, r.o)
        r.o += self.m*self.n*4
    def dot_row(self, vec, i):
        return sum(a*b for a,b in zip(self.data[i*self.n:(i+1)*self.n], vec))

class FastText:
    def __init__(self, path):
        r = Reader(open(path,'rb').read())
        assert r.i32() == MAGIC
        self.version = r.i32()
        self.dim = r.i32(); self.ws = r.i32(); self.epoch = r.i32(); self.minCount = r.i32()
        self.neg = r.i32(); self.wordNgrams = r.i32(); self.loss = r.i32(); self.model = r.i32()
        self.bucket = r.i32(); self.minn = r.i32(); self.maxn = r.i32(); self.lrUpdateRate = r.i32()
        self.t = struct.unpack_from('<d', r.d, r.o)[0]; r.o += 8
        size = r.i32(); self.nwords = r.i32(); self.nlabels = r.i32()
        ntokens = r.i64(); pruneidx_size = r.i64()
        self.words = []; self.word2id = {}
        self.counts = []
        for _ in range(size):
            w = r.cstr(); count = r.i64(); etype = r.u8()
            self.words.append(w); self.word2id[w] = len(self.words)-1
            self.counts.append(count)
        self.pruneidx = {}
        for _ in range(pruneidx_size):
            k = r.i32(); v = r.i32(); self.pruneidx[k] = v
        quant_input = bool(r.u8())
        self.input = Matrix(r) if quant_input else DenseMatrix(r)
        qout = bool(r.u8())
        self.output = Matrix(r) if (quant_input and qout) else DenseMatrix(r)
        # loss enum: hs=1, ns=2, softmax=3, ova=4. lid.176.ftz is hs (loss==1).
        assert self.loss == 1, 'only hierarchical softmax supported'
        self.build_tree([self.counts[self.nwords + i] for i in range(self.nlabels)])
    @staticmethod
    def hash_bytes(b):
        # Dictionary::hash: FNV-1a over int8_t(char) values, uint32 arithmetic
        h = 2166136261
        for c in b:
            sc = c - 256 if c >= 128 else c
            h = ((h ^ (sc & 0xffffffff)) * 16777619) & 0xffffffff
        return h
    def push_hash(self, out, h):
        # Dictionary::pushHash: buckets are remapped through pruneidx; unknown buckets are dropped
        if not self.pruneidx: return
        if h not in self.pruneidx: return
        out.append(self.nwords + self.pruneidx[h])
    def compute_subwords(self, w, out):
        # Dictionary::computeSubwords on UTF-8 bytes (w already contains '<' and '>')
        n = len(w)
        for i in range(n):
            if (w[i] & 0xC0) == 0x80: continue
            j = i; cnt = 1; ngram = bytearray()
            while j < n and cnt <= self.maxn:
                ngram.append(w[j]); j += 1
                while j < n and (w[j] & 0xC0) == 0x80:
                    ngram.append(w[j]); j += 1
                if cnt >= self.minn and not (cnt == 1 and (i == 0 or j == n)):
                    self.push_hash(out, self.hash_bytes(bytes(ngram)) % self.bucket)
                cnt += 1
    def get_line(self, text, eol=True):
        # Dictionary::getLine (supervised): whitespace split on bytes, EOS token at end
        import re
        out = []
        for tok in re.findall(rb'[^ \n\r\t\x0b\x0c\x00]+', text.encode('utf-8')):
            wid = self.word2id.get(tok.decode('utf-8', 'surrogateescape'), -1)
            if wid >= self.nwords:
                continue  # label tokens are not features
            if wid >= 0:
                out.append(wid)                       # in-vocab word row
                self.compute_subwords(b'<' + tok + b'>', out)  # cached subwords == recompute
            else:
                self.compute_subwords(b'<' + tok + b'>', out)
        if eol: out.append(0)   # trailing newline -> </s> (word row 0), no subwords
        return out
    def build_tree(self, counts):
        osz = len(counts)
        BIG = 10**15
        n = 2*osz - 1
        parent = [-1]*n; left = [-1]*n; right = [-1]*n; cnt = [BIG]*n; binary = [False]*n
        for i in range(osz): cnt[i] = counts[i]
        leaf = osz - 1; node = osz
        for i in range(osz, 2*osz - 1):
            mini = [0, 0]
            for j in range(2):
                if leaf >= 0 and cnt[leaf] < cnt[node]:
                    mini[j] = leaf; leaf -= 1
                else:
                    mini[j] = node; node += 1
            left[i] = mini[0]; right[i] = mini[1]
            cnt[i] = cnt[mini[0]] + cnt[mini[1]]
            parent[mini[0]] = i; parent[mini[1]] = i
            binary[mini[1]] = True
        self.tree = (left, right, parent, binary)
        self.osz = osz
    def hs_predict_all(self, hidden):
        """Return probabilities for all labels via tree DFS (fastText HierarchicalSoftmaxLoss::dfs)."""
        left, right, _, _ = self.tree
        out = [0.0]*self.osz
        def dfs(node, score):
            if left[node] == -1 and right[node] == -1:
                out[node] = math.exp(score); return
            f = self.output.dot_row(hidden, node - self.osz)
            f = 1.0/(1.0 + math.exp(-f))
            dfs(left[node], score + std_log(1.0 - f))
            dfs(right[node], score + std_log(f))
        dfs(2*self.osz - 2, 0.0)
        return out
    def predict(self, text, k=3, eol=True):
        ids = self.get_line(text, eol=eol)
        hidden = [0.0]*self.dim
        for idx in ids:
            if idx < self.input.m: self.input.add_row(hidden, idx)
        if ids: hidden = [v/len(ids) for v in hidden]
        probs = self.hs_predict_all(hidden)
        res = [(self.words[self.nwords+i].replace('__label__',''), probs[i]) for i in range(self.osz)]
        return sorted(res, key=lambda x: -x[1])[:k]

if __name__ == '__main__':
    ft = FastText(sys.argv[1])
    print("args:", ft.version, ft.dim, ft.wordNgrams, ft.bucket, ft.minn, ft.maxn, ft.nwords, ft.nlabels, "input", type(ft.input).__name__, ft.input.m, ft.input.n)
    for s in ["hello world", "Привет, как дела?", "Bonjour le monde", "こんにちは、お元気ですか？", "Hallo Welt, wie geht es dir?", "Guten Morgen", "Вітаю, як справи?", "გამარჯობა, როგორ ხარ?", "مرحبا كيف حالك", "नमस्ते, आप कैसे हैं?", "This is a test sentence for language identification."]:
        print(repr(s), ft.predict(s))
