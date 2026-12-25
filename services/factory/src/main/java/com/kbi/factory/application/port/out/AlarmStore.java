package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.ClearedAlarmRecord;

/** Stores the alarms that approvers cleared. A cleared alarm is never changed. */
public interface AlarmStore {

  /**
   * Stores the alarm with its audit event and the change of the run it brings, as one transaction.
   * Fails with a concurrent change error when the run or its cleared alarms changed.
   */
  void clear(ClearedAlarmRecord record);
}
