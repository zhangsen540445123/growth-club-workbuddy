function createReviewDraftSync(save, identity, status) {
  let timer = null, pending = null, revision = 0, chain = Promise.resolve(), disposed = false;
  function flush() {
    clearTimeout(timer);
    timer = null;
    const item = pending;
    pending = null;
    if (!item) return chain;
    chain = chain.then(function () {
      if (item.identity !== identity()) return;
      return save(item.payload).then(function () {
        if (!disposed && item.revision === revision) status('saved', item.payload.week);
      }, function () {
        if (!disposed && item.revision === revision) status('failed', item.payload.week);
      });
    });
    return chain;
  }
  return {
    schedule: function (payload) {
      pending = {payload: JSON.parse(JSON.stringify(payload)), identity: identity(), revision: ++revision};
      status('pending', payload.week);
      clearTimeout(timer);
      timer = setTimeout(flush, 900);
    },
    flush: flush,
    dispose: function () { disposed = true; return flush(); }
  };
}
module.exports = {createReviewDraftSync};
